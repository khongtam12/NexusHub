package iuh.fit.knowledgeservice.service;

import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GithubAppAuthTest {

    private static KeyPair generateRsaKeyPair() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }

    private static String toPkcs8Pem(KeyPair keyPair) {
        String base64 = Base64.getEncoder().encodeToString(keyPair.getPrivate().getEncoded());
        return "-----BEGIN PRIVATE KEY-----\n" + base64 + "\n-----END PRIVATE KEY-----\n";
    }

    private static GithubAppAuth authWith(String appId, String privateKeyPem) {
        GithubAppAuth auth = new GithubAppAuth();
        auth.appId = appId;
        auth.privateKeyPem = privateKeyPem;
        return auth;
    }

    @Test
    void signAppJwt_producesValidSignature_verifiableWithPublicKey() throws Exception {
        KeyPair keyPair = generateRsaKeyPair();
        GithubAppAuth auth = authWith("123456", toPkcs8Pem(keyPair));

        String jwt = auth.signAppJwt();
        SignedJWT parsed = SignedJWT.parse(jwt);

        assertTrue(parsed.verify(new RSASSAVerifier((RSAPublicKey) keyPair.getPublic())),
                "chữ ký phải xác minh được bằng đúng public key tương ứng");
    }

    @Test
    void signAppJwt_setsIssuerToAppId() throws Exception {
        KeyPair keyPair = generateRsaKeyPair();
        GithubAppAuth auth = authWith("123456", toPkcs8Pem(keyPair));

        SignedJWT parsed = SignedJWT.parse(auth.signAppJwt());
        assertEquals("123456", parsed.getJWTClaimsSet().getIssuer());
    }

    @Test
    void signAppJwt_expiresUnder10Minutes() throws Exception {
        KeyPair keyPair = generateRsaKeyPair();
        GithubAppAuth auth = authWith("123456", toPkcs8Pem(keyPair));

        JWTClaimsSet claims = SignedJWT.parse(auth.signAppJwt()).getJWTClaimsSet();
        Duration lifetime = Duration.between(claims.getIssueTime().toInstant(), claims.getExpirationTime().toInstant());

        assertTrue(lifetime.toSeconds() < 600, "phải dưới 10 phút, thực tế: " + lifetime);
        assertTrue(lifetime.toSeconds() >= 8 * 60, "phải gần trần cho phép, thực tế: " + lifetime);
    }

    @Test
    void signAppJwt_missingAppId_throwsClearError() {
        GithubAppAuth auth = authWith("", "irrelevant");
        IllegalStateException e = assertThrows(IllegalStateException.class, auth::signAppJwt);
        assertTrue(e.getMessage().contains("GITHUB_APP_ID"), e.getMessage());
    }

    @Test
    void signAppJwt_missingPrivateKey_throwsClearError() {
        GithubAppAuth auth = authWith("123456", "");
        IllegalStateException e = assertThrows(IllegalStateException.class, auth::signAppJwt);
        assertTrue(e.getMessage().contains("GITHUB_APP_PRIVATE_KEY"), e.getMessage());
    }

    @Test
    void signAppJwt_pkcs1FormatKey_throwsErrorWithConversionInstructions() {
        String pkcs1Pem = "-----BEGIN RSA PRIVATE KEY-----\nMIIBOgIBAAJBAK...\n-----END RSA PRIVATE KEY-----\n";
        GithubAppAuth auth = authWith("123456", pkcs1Pem);

        IllegalStateException e = assertThrows(IllegalStateException.class, auth::signAppJwt);
        assertTrue(e.getMessage().contains("PKCS#1"), e.getMessage());
        assertTrue(e.getMessage().contains("openssl pkcs8"), e.getMessage());
    }

    @Test
    void signAppJwt_garbageKey_throwsClearError() {
        GithubAppAuth auth = authWith("123456", "-----BEGIN PRIVATE KEY-----\nbm90LWEta2V5\n-----END PRIVATE KEY-----\n");
        assertThrows(IllegalStateException.class, auth::signAppJwt);
    }
}
