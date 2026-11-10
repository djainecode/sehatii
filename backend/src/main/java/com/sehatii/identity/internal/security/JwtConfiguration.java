package com.sehatii.identity.internal.security;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.util.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * RS256 signing and verification (S5-42 a; S7-12 A: Spring Security's JOSE support, Nimbus underneath; security
 * summary 1.2, section 1). The monolith signs with the private key; anything that only verifies (a gateway after
 * extraction, deployment 1.0) needs the public key alone.
 *
 * <p>The keys come from {@code SEHATII_JWT_PRIVATE_KEY} (PKCS#8 PEM) and {@code SEHATII_JWT_PUBLIC_KEY} (X.509
 * PEM): from {@code backend/.env} in dev (scripts/GenerateDevSecrets.java), from the environment in the demo. A
 * value may carry its line breaks as the two characters {@code \n} (how Compose passes a one-line PEM through) or
 * as real ones. If they're missing, startup stops with a message saying where they come from. Only the test
 * profile sets {@code sehatii.jwt.ephemeral-keys=true}, which generates a fresh pair in memory for the run, so CI
 * needs no secret. At startup the pair signs and verifies a probe, so a mismatched pair fails at once, not at the
 * first refresh.
 *
 * <p>Verification checks the signature (RS256 only), the issuer, and the expiry against the application's
 * {@code java.time.Clock} (IF-19), with no clock skew: everything here runs on one machine.
 */
@Configuration(proxyBeanMethods = false)
class JwtConfiguration {

    static final String ISSUER = "sehatii";

    private final RSAPublicKey publicKey;
    private final RSAPrivateKey privateKey;

    JwtConfiguration(@Value("${sehatii.jwt.private-key:}") String privatePem,
            @Value("${sehatii.jwt.public-key:}") String publicPem,
            @Value("${sehatii.jwt.ephemeral-keys:false}") boolean ephemeral) throws Exception {
        if (privatePem.isBlank() || publicPem.isBlank()) {
            if (!ephemeral) {
                throw new IllegalStateException("SEHATII_JWT_PRIVATE_KEY and SEHATII_JWT_PUBLIC_KEY must both be set"
                        + " (S5-42 c). In dev, run 'java scripts/GenerateDevSecrets.java' in backend/ to write"
                        + " backend/.env; for the demo, pass both to the backend container (backend/compose.yaml).");
            }
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair pair = generator.generateKeyPair();
            this.publicKey = (RSAPublicKey) pair.getPublic();
            this.privateKey = (RSAPrivateKey) pair.getPrivate();
        } else {
            KeyFactory rsa = KeyFactory.getInstance("RSA");
            this.privateKey = (RSAPrivateKey) rsa.generatePrivate(new PKCS8EncodedKeySpec(der(privatePem)));
            this.publicKey = (RSAPublicKey) rsa.generatePublic(new X509EncodedKeySpec(der(publicPem)));
        }
        checkPair(publicKey, privateKey);
    }

    @Bean
    JwtEncoder jwtEncoder() {
        return NimbusJwtEncoder.withKeyPair(publicKey, privateKey).algorithm(SignatureAlgorithm.RS256).build();
    }

    @Bean
    JwtDecoder jwtDecoder(java.time.Clock clock) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(publicKey)
                .signatureAlgorithm(SignatureAlgorithm.RS256).build();
        JwtTimestampValidator expiry = new JwtTimestampValidator(Duration.ZERO);
        expiry.setClock(clock);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(expiry, new JwtIssuerValidator(ISSUER)));
        return decoder;
    }

    /** The DER bytes of a PEM, whether its line breaks are real or written as the two characters \n. */
    static byte[] der(String pem) {
        String body = pem.replace("\\n", "\n")
                .replaceAll("-----BEGIN [A-Z ]+-----", "")
                .replaceAll("-----END [A-Z ]+-----", "")
                .replaceAll("\\s", "");
        return Base64.getDecoder().decode(body);
    }

    private static void checkPair(RSAPublicKey publicKey, RSAPrivateKey privateKey) throws Exception {
        byte[] probe = "sehatii key pair check".getBytes(StandardCharsets.UTF_8);
        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(privateKey);
        signer.update(probe);
        byte[] signature = signer.sign();
        Signature verifier = Signature.getInstance("SHA256withRSA");
        verifier.initVerify(publicKey);
        verifier.update(probe);
        if (!verifier.verify(signature)) {
            throw new IllegalStateException("SEHATII_JWT_PUBLIC_KEY doesn't match SEHATII_JWT_PRIVATE_KEY (S5-42 a):"
                    + " regenerate both with scripts/GenerateDevSecrets.java --force");
        }
    }
}
