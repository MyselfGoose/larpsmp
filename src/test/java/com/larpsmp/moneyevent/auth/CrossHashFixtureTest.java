package com.larpsmp.moneyevent.auth;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Generates a known Argon2id PHC hash and writes it to a fixture file that the
 * Node.js test suite reads and verifies with @node-rs/argon2.
 *
 * <p>This is the Java → Node direction of the cross-language hash compatibility test.
 * The Node test verifies the reverse direction by producing its own hash that this test reads.
 */
final class CrossHashFixtureTest {

    private static final String FIXTURE_PASSWORD = "cross-hash-fixture-password-2024";
    private static final Path FIXTURE_DIR = Path.of("src/test/resources/fixtures");
    private static final Path JAVA_HASH_FILE = FIXTURE_DIR.resolve("java-argon2-hash.txt");
    private static final Path NODE_HASH_FILE = FIXTURE_DIR.resolve("node-argon2-hash.txt");

    @Test
    void generateJavaHashFixture() throws IOException {
        PasswordHasher hasher = new PasswordHasher();
        // The fixture is committed: keep a valid one instead of rewriting a tracked file every run.
        if (Files.exists(JAVA_HASH_FILE) && hasher.verify(FIXTURE_PASSWORD, Files.readString(JAVA_HASH_FILE).trim())) {
            return;
        }
        String hash = hasher.hash(FIXTURE_PASSWORD);

        Files.createDirectories(FIXTURE_DIR);
        Files.writeString(JAVA_HASH_FILE, hash);

        // Self-check
        assertTrue(hasher.verify(FIXTURE_PASSWORD, hash));
    }

    @Test
    void verifyNodeHashIfPresent() throws IOException {
        if (!Files.exists(NODE_HASH_FILE)) {
            // The Node test hasn't run yet; skip gracefully.
            return;
        }

        String nodeHash = Files.readString(NODE_HASH_FILE).trim();
        PasswordHasher hasher = new PasswordHasher();
        assertTrue(hasher.verify(FIXTURE_PASSWORD, nodeHash),
                "Java should verify a hash produced by Node: " + nodeHash);
        assertFalse(hasher.verify("wrong-password", nodeHash));
    }
}
