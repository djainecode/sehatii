package com.sehatii.identity.internal.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.TestcontainersConfiguration;
import com.sehatii.WebTestSupport;
import com.sehatii.identity.internal.application.SessionService;
import com.sehatii.identity.internal.application.SessionService.Outcome;
import com.sehatii.identity.internal.application.SessionService.RefreshResult;
import com.sehatii.identity.internal.domain.RefreshToken;
import com.sehatii.identity.internal.persistence.RefreshTokenRepository;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * T-2012, SQ-12: refresh rotation with two tabs at once (S5-36 A; CV-10.2). Both tabs send the same refresh token
 * in the same moment: one rotates it, the other gets a sibling inside the 30-second grace, and nobody is logged
 * out. The same token presented after the grace is reuse: the whole family is revoked. Then EP-004 over HTTP,
 * including its 401, plan 1.8's "one sample endpoint returns the standard error format".
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({ TestcontainersConfiguration.class, WebTestSupport.class })
class RefreshRotationTests {

    @Autowired
    SessionService sessions;

    @Autowired
    RefreshTokenRepository refreshTokens;

    @Autowired
    WebTestSupport.Accounts accounts;

    @Autowired
    WebTestSupport.MutableClock clock;

    @Autowired
    MockMvc mvc;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void t2012_twoTabsRefreshAtOnce_oneRotatesTheOtherGetsASibling_laterReuseRevokesTheFamily() throws Exception {
        long patient = accounts.create("PATIENT");
        String rt1 = accounts.session(patient)[1].getValue();
        UUID family = refreshTokens.findByTokenHash(SessionService.hashOf(rt1)).orElseThrow().getFamilyId();

        // two tabs, one cookie jar, the same second
        ExecutorService tabs = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<RefreshResult>> futures;
        try {
            futures = List.of(tabs.submit(() -> refreshAfter(ready, go, rt1)),
                    tabs.submit(() -> refreshAfter(ready, go, rt1)));
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            RefreshResult a = futures.get(0).get(30, TimeUnit.SECONDS);
            RefreshResult b = futures.get(1).get(30, TimeUnit.SECONDS);

            assertThat(Set.of(a.outcome(), b.outcome())).containsExactlyInAnyOrder(Outcome.ROTATED,
                    Outcome.GRACE_SIBLING);
            String tokenA = a.tokens().orElseThrow().refreshToken();
            String tokenB = b.tokens().orElseThrow().refreshToken();
            assertThat(tokenA).isNotEqualTo(tokenB).isNotEqualTo(rt1);
            assertThat(refreshTokens.countByFamilyId(family)).as("RT-1, the rotation, the sibling").isEqualTo(3);
            assertThat(refreshTokens.countByFamilyIdAndRevokedAtIsNull(family)).isEqualTo(3);
            RefreshToken first = refreshTokens.findByTokenHash(SessionService.hashOf(rt1)).orElseThrow();
            assertThat(first.isReplaced()).as("RT-1 is replaced once, by the rotation").isTrue();

            // 31 seconds later, RT-1 again: reuse, the whole family goes
            clock.advance(Duration.ofSeconds(31));
            RefreshResult reuse = sessions.refresh(rt1);
            assertThat(reuse.outcome()).isEqualTo(Outcome.REUSE_FAMILY_REVOKED);
            assertThat(reuse.succeeded()).isFalse();
            assertThat(refreshTokens.countByFamilyIdAndRevokedAtIsNull(family)).isZero();
            // and the tokens the tabs got no longer work
            assertThat(sessions.refresh(tokenA).outcome()).isEqualTo(Outcome.REFUSED);
            assertThat(sessions.refresh(tokenB).outcome()).isEqualTo(Outcome.REFUSED);
        } finally {
            tabs.shutdownNow();
        }
    }

    @Test
    void t2012_ep004OverHttp_rotatesWith204_orAnswersTheStandard401AndClearsBothCookies() throws Exception {
        long patient = accounts.create("PATIENT");
        Cookie refresh = accounts.session(patient)[1];

        MvcResult ok = mvc.perform(post("/api/v1/auth/refresh").cookie(refresh, WebTestSupport.csrfCookie())
                        .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE))
                .andExpect(status().isNoContent()).andReturn();
        String newRt = CookieTests.setCookie(ok, SessionCookies.REFRESH);
        assertThat(newRt).doesNotStartWith(SessionCookies.REFRESH + "=" + refresh.getValue() + ";");

        // an unknown refresh token: 401 NOT_AUTHENTICATED, in CV-09's shape, both cookies cleared
        MvcResult refused = mvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie(SessionCookies.REFRESH, "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"),
                                WebTestSupport.csrfCookie())
                        .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.title").value("Unauthorized"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail").isString())
                .andExpect(jsonPath("$.instance").value("/api/v1/auth/refresh"))
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"))
                .andExpect(jsonPath("$.fieldErrors").isArray())
                .andExpect(jsonPath("$.fieldErrors").isEmpty())
                .andExpect(jsonPath("$.params").isMap())
                .andReturn();
        String requestId = refused.getResponse().getHeader("X-Request-Id");
        assertThat(requestId).isNotBlank();
        assertThat(refused.getResponse().getContentAsString()).contains("\"requestId\":\"" + requestId + "\"");
        assertThat(CookieTests.setCookie(refused, SessionCookies.ACCESS)).contains("Max-Age=0");
        assertThat(CookieTests.setCookie(refused, SessionCookies.REFRESH)).contains("Max-Age=0");
    }

    private RefreshResult refreshAfter(CountDownLatch ready, CountDownLatch go, String token) throws Exception {
        ready.countDown();
        go.await();
        return sessions.refresh(token);
    }
}
