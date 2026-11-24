package com.sehatii.search.internal.web;

import com.sehatii.directory.ReferenceData;
import com.sehatii.directory.ReferenceKind;
import com.sehatii.scheduling.NextAvailability.NextSlot;
import com.sehatii.search.internal.query.DoctorSearch;
import com.sehatii.shared.Clock;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.Problem;
import com.sehatii.shared.RateLimit;
import com.sehatii.shared.RateLimiter;
import com.sehatii.shared.RequestLanguage;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * EP-100 {@code GET /api/v1/search/doctors} ({@code searchDoctors}; T-4100), slice 6's D2 (slice 6 guide 0.4,
 * section 2), for anyone, with no session (contract 1.1 gives it no 401, so it's on S9-24 B's list).
 *
 * <p><b>The order of checks</b> (permissions 1.8, section 1): the rate limit first, 60 per minute per IP
 * (SEARCH_PER_IP; 429 RATE_LIMITED), then every parameter at once (400 VALIDATION_FAILED, one field error each). The
 * parameters are read as plain values and checked here, not by Bean Validation, which would run before the limit.
 * Only a value of the wrong type (a page that isn't a number, a date that isn't a date) is refused by Spring before
 * the limit.
 *
 * <p><b>What it applies</b> (S9-27 A, widened; slice 6's D4): every filter, and two orders:
 * <ul>
 *   <li>{@code sort=EARLIEST}, the default (BR-25): doctors with a next-available value first, by it; then the others;
 *       ties and the others by family name, first name and id;</li>
 *   <li>{@code sort=NAME}: family name, first name, id;</li>
 *   <li>{@code sort=PRICE} is refused: NOT_ALLOWED on {@code sort}, until V1-D builds the price sort (T-1514).</li>
 * </ul>
 * Each card carries its next-available value, its chips (the first day's starts of the offering with the earliest
 * start, for the shortest type) and each offering's own first start, from IF-09 (S5-33 A). {@code from} and {@code
 * to} bound that value: today to today + 28 days (contract 1.1), {@code to} not before {@code from}; outside, 400
 * OUT_OF_RANGE with the bounds. A doctor with no value in the window still appears, after those with one (log 8.2).
 * Labels come in the language of {@code Accept-Language}, named in {@code Content-Language}, as on the reference lists.
 * The parameters are declared with the contract's schemas, so the contract check (T-9001) compares them as the
 * contract writes them.
 */
@RestController
class SearchController {

    record Term(String kind, String code, String label) {
    }

    record CodeLabel(String code, String label) {
    }

    record StructuredLabel(String kind, String label) {
    }

    record GeoPoint(double lat, double lng) {
    }

    /** The minimal card (CMP-05, FR-DOC-09) and the badges. */
    record DoctorCard(String slug, String firstName, String familyName, String specialtyLabel, String photoUrl,
            boolean verified, StructuredLabel locationLine, List<CodeLabel> spokenLanguages,
            boolean coverageAgreement, boolean videoAvailable, boolean phoneOnly, String publicPhone) {
    }

    record CardPrice(int amount, String forType) {
    }

    record ResultOffering(long id, String type, StructuredLabel locationLine, GeoPoint point,
            Instant nextAvailableAt) {
    }

    record ChipType(long id, String name, int durationMinutes) {
    }

    record FirstDay(LocalDate date, List<Instant> startsAt) {
    }

    /** Null for a doctor with no next-available value. */
    record ResultChips(ChipType consultationType, long offeringId, FirstDay firstDay) {
    }

    record SearchResult(DoctorCard doctor, CardPrice price, List<ResultOffering> offerings, ResultChips chips,
            Instant nextAvailableAt) {
    }

    record SearchPage(Term term, List<SearchResult> items, int page, int size, long totalItems, long totalPages) {
    }

    private static final Pattern CODE = Pattern.compile("^[A-Z0-9][A-Z0-9-]{0,39}$");
    private static final Pattern WILAYA = Pattern.compile("^\\d{2}$");
    private static final Pattern COMMUNE = Pattern.compile("^\\d{4}$");
    private static final Pattern LANGUAGE = Pattern.compile("^[a-z]{2,3}$");
    private static final List<String> VISIT_TYPES = List.of("IN_PERSON", "VIDEO", "HOME");
    /** The sorts D2 answers; PRICE is in the contract and refused until V1-D (S9-27 A). */
    private static final List<String> SORTS = List.of("EARLIEST", "NAME");
    private static final int MAX_LANGUAGES = 10;
    private static final int MAX_SIZE = 50;
    private static final int MAX_PRICE = 1_000_000;

    /** {@code from} and {@code to}: today to today plus 28 days, inclusive (contract 1.1). */
    private static final int MAX_DAYS_AHEAD = 28;

    private final DoctorSearch search;
    private final ReferenceData reference;
    private final RateLimiter limiter;
    private final Clock clock;

    SearchController(DoctorSearch search, ReferenceData reference, RateLimiter limiter, Clock clock) {
        this.search = search;
        this.reference = reference;
        this.limiter = limiter;
        this.clock = clock;
    }

    @GetMapping("/api/v1/search/doctors")
    @Parameter(name = HttpHeaders.ACCEPT_LANGUAGE, in = ParameterIn.HEADER, required = false,
            schema = @Schema(ref = "#/components/schemas/Language"))
    SearchPage searchDoctors(
            @Parameter(schema = @Schema(ref = "#/components/schemas/SpecialtyCode"))
            @RequestParam(name = "specialtyCode", required = false) String specialtyCode,
            @RequestParam(name = "serviceCode", required = false) String serviceCode,
            @Parameter(schema = @Schema(ref = "#/components/schemas/VisitType"))
            @RequestParam(name = "visitType", required = false) String visitType,
            @Parameter(schema = @Schema(ref = "#/components/schemas/WilayaCode"))
            @RequestParam(name = "wilayaCode", required = false) String wilayaCode,
            @Parameter(schema = @Schema(ref = "#/components/schemas/CommuneCode"))
            @RequestParam(name = "communeCode", required = false) String communeCode,
            @Parameter(schema = @Schema(ref = "#/components/schemas/LocalDate"))
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate from,
            @Parameter(schema = @Schema(ref = "#/components/schemas/LocalDate"))
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "spokenLanguage", required = false) List<String> spokenLanguage,
            @RequestParam(name = "coverageAgreement", required = false) Boolean coverageAgreement,
            @Parameter(schema = @Schema(ref = "#/components/schemas/Price"))
            @RequestParam(name = "minPrice", required = false) Integer minPrice,
            @Parameter(schema = @Schema(ref = "#/components/schemas/Price"))
            @RequestParam(name = "maxPrice", required = false) Integer maxPrice,
            @RequestParam(name = "sort", required = false) String sort,
            @Parameter(schema = @Schema(type = "integer"))
            @RequestParam(name = "page", required = false) Integer page,
            @Parameter(schema = @Schema(type = "integer"))
            @RequestParam(name = "size", required = false) Integer size,
            HttpServletRequest request, HttpServletResponse response) {
        limiter.consume(RateLimit.SEARCH_PER_IP, request.getRemoteAddr());

        String visit = visitType == null ? "IN_PERSON" : visitType;
        int pageNumber = page == null ? 1 : page;
        int pageSize = size == null ? 10 : size;
        List<String> languages = spokenLanguage == null ? List.of() : spokenLanguage;
        List<Problem.FieldProblem> problems = new ArrayList<>();
        format(problems, "specialtyCode", specialtyCode, CODE);
        format(problems, "serviceCode", serviceCode, CODE);
        if (specialtyCode != null && serviceCode != null) {
            problems.add(InvalidFieldsException.field("serviceCode", ErrorCode.NOT_ALLOWED));
        }
        if (!VISIT_TYPES.contains(visit)) {
            problems.add(InvalidFieldsException.field("visitType", ErrorCode.NOT_ALLOWED,
                    Map.of("allowed", VISIT_TYPES)));
        }
        format(problems, "wilayaCode", wilayaCode, WILAYA);
        format(problems, "communeCode", communeCode, COMMUNE);
        if (wilayaCode == null && (communeCode != null || visit.equals("HOME"))) {
            problems.add(InvalidFieldsException.field("wilayaCode", ErrorCode.REQUIRED));
        }
        if (languages.size() > MAX_LANGUAGES) {
            problems.add(InvalidFieldsException.field("spokenLanguage", ErrorCode.OUT_OF_RANGE,
                    Map.of("min", 0, "max", MAX_LANGUAGES)));
        }
        for (String language : languages) {
            if (language == null || !LANGUAGE.matcher(language).matches()) {
                problems.add(InvalidFieldsException.field("spokenLanguage", ErrorCode.INVALID_FORMAT));
                break;
            }
        }
        range(problems, "minPrice", minPrice, 0, MAX_PRICE);
        range(problems, "maxPrice", maxPrice, 0, MAX_PRICE);
        if (sort != null && !SORTS.contains(sort)) {
            problems.add(InvalidFieldsException.field("sort", ErrorCode.NOT_ALLOWED, Map.of("allowed", SORTS)));
        }
        LocalDate today = LocalDate.ofInstant(clock.now(), Clock.ZONE);
        LocalDate lastDay = today.plusDays(MAX_DAYS_AHEAD);
        if (from != null && (from.isBefore(today) || from.isAfter(lastDay))) {
            problems.add(InvalidFieldsException.field("from", ErrorCode.OUT_OF_RANGE,
                    Map.of("min", today.toString(), "max", lastDay.toString())));
        }
        LocalDate toMin = from != null && !from.isBefore(today) ? from : today;
        if (to != null && (to.isBefore(toMin) || to.isAfter(lastDay))) {
            problems.add(InvalidFieldsException.field("to", ErrorCode.OUT_OF_RANGE,
                    Map.of("min", toMin.toString(), "max", lastDay.toString())));
        }
        range(problems, "page", pageNumber, 1, Integer.MAX_VALUE);
        range(problems, "size", pageSize, 1, MAX_SIZE);
        if (!problems.isEmpty()) {
            throw new InvalidFieldsException(problems);
        }

        String language = RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
        response.setHeader(HttpHeaders.CONTENT_LANGUAGE, language);
        DoctorSearch.Page found = search.search(new DoctorSearch.Filter(specialtyCode, serviceCode, visit,
                wilayaCode, communeCode, List.copyOf(new HashSet<>(languages)), Boolean.TRUE.equals(coverageAgreement),
                minPrice, maxPrice, "NAME".equals(sort) ? "NAME" : "EARLIEST", from, to, pageNumber, pageSize));
        return page(found, specialtyCode, serviceCode, wilayaCode, pageNumber, pageSize, language);
    }

    private SearchPage page(DoctorSearch.Page found, String specialtyCode, String serviceCode, String wilayaCode,
            int page, int size, String language) {
        Set<String> specialties = new HashSet<>();
        Set<String> communes = new HashSet<>();
        Set<String> wilayas = new HashSet<>();
        Set<String> languages = new HashSet<>();
        if (specialtyCode != null) {
            specialties.add(specialtyCode);
        }
        if (wilayaCode != null) {
            wilayas.add(wilayaCode);
        }
        for (DoctorSearch.Hit hit : found.hits()) {
            DoctorSearch.Entry e = hit.entry();
            specialties.add(e.specialtyCode());
            if ("COMMUNE".equals(e.locationKind())) {
                communes.add(e.locationCode());
            } else if ("HOME_AREA".equals(e.locationKind())) {
                wilayas.add(e.locationCode());
            }
            languages.addAll(hit.spokenLanguages());
            for (DoctorSearch.Offering o : hit.matching()) {
                if (o.communeCode() != null) {
                    communes.add(o.communeCode());
                }
            }
        }
        Map<String, String> specialtyLabels = reference.labels(ReferenceKind.SPECIALTY, specialties, language);
        Map<String, String> communeLabels = reference.labels(ReferenceKind.COMMUNE, communes, language);
        Map<String, String> wilayaLabels = reference.labels(ReferenceKind.WILAYA, wilayas, language);
        Map<String, String> languageLabels = reference.labels(ReferenceKind.LANGUAGE, languages, language);

        Term term = null;
        if (specialtyCode != null) {
            term = new Term("SPECIALTY", specialtyCode, specialtyLabels.get(specialtyCode));
        } else if (serviceCode != null) {
            term = new Term("SERVICE", serviceCode,
                    reference.labels(ReferenceKind.SERVICE, List.of(serviceCode), language).get(serviceCode));
        }

        List<SearchResult> items = new ArrayList<>();
        for (DoctorSearch.Hit hit : found.hits()) {
            DoctorSearch.Entry e = hit.entry();
            StructuredLabel location = switch (e.locationKind()) {
                case "COMMUNE" -> new StructuredLabel("COMMUNE", communeLabels.get(e.locationCode()));
                case "HOME_AREA" -> new StructuredLabel("HOME_AREA", wilayaLabels.get(e.locationCode()));
                default -> new StructuredLabel("VIDEO", null);
            };
            DoctorCard card = new DoctorCard(e.slug(), e.firstName(), e.familyName(),
                    specialtyLabels.get(e.specialtyCode()),
                    e.photoVersion() == null ? null : "/api/v1/doctors/" + e.slug() + "/photo?v=" + e.photoVersion(),
                    e.verified(), location,
                    hit.spokenLanguages().stream().map(c -> new CodeLabel(c, languageLabels.get(c))).toList(),
                    e.coverageAgreement(), hit.offerings().stream().anyMatch(o -> o.type().equals("VIDEO")),
                    "PHONE_ONLY".equals(e.bookingMode()), e.publicPhone());
            CardPrice price = e.lowestPrice() == null ? null : new CardPrice(e.lowestPrice(), e.lowestPriceTypeName());
            NextSlot next = hit.next();
            List<ResultOffering> offerings = hit.matching().stream().map(o -> new ResultOffering(o.offeringId(),
                    o.type(), offeringLine(o, wilayaCode, communeLabels, wilayaLabels), point(o),
                    next == null ? null : next.offeringStarts().get(o.offeringId()))).toList();
            items.add(new SearchResult(card, price, offerings, chips(next), next == null ? null : next.startAt()));
        }
        long totalPages = (found.totalItems() + size - 1) / size;
        return new SearchPage(term, items, page, size, found.totalItems(), totalPages);
    }

    /**
     * A matching offering's place line (contract fit 1.0, ResultOffering): its commune for a cabinet or a clinic,
     * VIDEO, or for a home offering the home area. A home offering matches only a HOME search, which always names a
     * wilaya, so the home area is the wilaya searched.
     */
    private static StructuredLabel offeringLine(DoctorSearch.Offering o, String wilayaCode,
            Map<String, String> communes, Map<String, String> wilayas) {
        return switch (o.type()) {
            case "CABINET", "CLINIC" -> new StructuredLabel("COMMUNE", communes.get(o.communeCode()));
            case "HOME" -> new StructuredLabel("HOME_AREA", wilayaCode == null ? null : wilayas.get(wilayaCode));
            default -> new StructuredLabel("VIDEO", null);
        };
    }

    /**
     * The card's chips (contract 1.1, ResultChips; S4-4): the shortest type (null when the doctor has none), the
     * offering with the earliest start, and that day's starts; null when the doctor has no value.
     */
    private static ResultChips chips(NextSlot next) {
        if (next == null) {
            return null;
        }
        ChipType type = next.consultationType() == null ? null : new ChipType(next.consultationType().typeId(),
                next.consultationType().name(), next.consultationType().durationMinutes());
        return new ResultChips(type, next.offeringId(), new FirstDay(next.firstDay(), next.firstDayStarts()));
    }

    /** The map pin of a cabinet or a clinic (FR-SRC-07); null for video and home. */
    private static GeoPoint point(DoctorSearch.Offering o) {
        return o.lat() == null || o.lng() == null ? null : new GeoPoint(o.lat().doubleValue(), o.lng().doubleValue());
    }

    private static void format(List<Problem.FieldProblem> problems, String field, String value, Pattern pattern) {
        if (value != null && !pattern.matcher(value).matches()) {
            problems.add(InvalidFieldsException.field(field, ErrorCode.INVALID_FORMAT));
        }
    }

    private static void range(List<Problem.FieldProblem> problems, String field, Integer value, int min, int max) {
        if (value != null && (value < min || value > max)) {
            problems.add(InvalidFieldsException.field(field, ErrorCode.OUT_OF_RANGE,
                    Map.of("min", min, "max", max)));
        }
    }
}
