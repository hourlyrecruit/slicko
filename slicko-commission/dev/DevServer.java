import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;

/**
 * LOCAL TESTING ONLY:  java dev/DevServer.java
 * Stands in for slicko-auth (JWKS on 8081) and slicko-seller (eligibility on 8083) and prints test tokens.
 * Stop the real auth and seller services first. The signing key lives only in this process.
 */
public class DevServer {

    static final String SELLER_ID = "7b3e9c44-1f2a-4d6b-9c77-5a1f2e3d4c55";
    static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();

    public static void main(String[] args) throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keys = generator.generateKeyPair();
        RSAPublicKey pub = (RSAPublicKey) keys.getPublic();
        String jwks = "{\"keys\":[{\"kty\":\"RSA\",\"use\":\"sig\",\"alg\":\"RS256\",\"kid\":\"dev\",\"n\":\""
            + unsigned(pub.getModulus()) + "\",\"e\":\"" + unsigned(pub.getPublicExponent()) + "\"}]}";

        HttpServer auth = HttpServer.create(new InetSocketAddress("127.0.0.1", 8081), 0);
        auth.createContext("/.well-known/jwks.json", x -> reply(x, jwks));
        auth.start();

        HttpServer seller = HttpServer.create(new InetSocketAddress("127.0.0.1", 8083), 0);
        seller.createContext("/internal/v1/sellers/", x -> reply(x,
            "{\"data\":{\"sellerId\":\"" + SELLER_ID + "\",\"status\":\"APPROVED\",\"eligible\":true}}"));
        seller.start();

        print(keys, "ADMIN A (creates)", "11111111-1111-1111-1111-111111111111", "ADMIN");
        print(keys, "ADMIN B (approves)", "22222222-2222-2222-2222-222222222222", "ADMIN");
        print(keys, "SELLER", "33333333-3333-3333-3333-333333333333", "SELLER");
        print(keys, "SUPPORT", "44444444-4444-4444-4444-444444444444", "SUPPORT");
        System.out.println("\nsellerId for the SELLER token: " + SELLER_ID);
        System.out.println("Running. Tokens last 12 hours. Ctrl+C to stop.");
    }

    static void print(KeyPair keys, String label, String subject, String role) throws Exception {
        long now = Instant.now().getEpochSecond();
        String header = "{\"alg\":\"RS256\",\"typ\":\"JWT\",\"kid\":\"dev\"}";
        String claims = "{\"iss\":\"slicko-auth\",\"aud\":[\"slicko\"],\"sub\":\"" + subject + "\",\"roles\":[\""
            + role + "\"],\"token_type\":\"access\",\"iat\":" + now + ",\"exp\":" + (now + 43200) + "}";
        String input = B64.encodeToString(header.getBytes(StandardCharsets.UTF_8)) + "."
            + B64.encodeToString(claims.getBytes(StandardCharsets.UTF_8));
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(keys.getPrivate());
        signature.update(input.getBytes(StandardCharsets.US_ASCII));
        System.out.println("\n=== " + label + " ===\n" + input + "." + B64.encodeToString(signature.sign()));
    }

    static String unsigned(BigInteger value) {
        byte[] bytes = value.toByteArray();
        int skip = bytes[0] == 0 ? 1 : 0;
        return B64.encodeToString(java.util.Arrays.copyOfRange(bytes, skip, bytes.length));
    }

    static void reply(HttpExchange exchange, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
