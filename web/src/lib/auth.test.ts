import { strict as assert } from "node:assert";
import { describe, it } from "node:test";
import { verify, hash } from "@node-rs/argon2";
import { readFileSync, writeFileSync, mkdirSync, existsSync } from "node:fs";
import { join, dirname } from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = dirname(fileURLToPath(import.meta.url));

const FIXTURE_PASSWORD = "cross-hash-fixture-password-2024";
const FIXTURE_DIR = join(__dirname, "../../../src/test/resources/fixtures");
const JAVA_HASH_FILE = join(FIXTURE_DIR, "java-argon2-hash.txt");
const NODE_HASH_FILE = join(FIXTURE_DIR, "node-argon2-hash.txt");

const ARGON2_OPTIONS = {
  memoryCost: 65536,
  timeCost: 3,
  parallelism: 1,
  outputLen: 32,
};

describe("cross-language Argon2id compatibility", () => {
  it("generates a Node hash fixture for Java to verify", async () => {
    const nodeHash = await hash(FIXTURE_PASSWORD, ARGON2_OPTIONS);
    assert.match(nodeHash, /^\$argon2id\$v=19\$/);

    const valid = await verify(nodeHash, FIXTURE_PASSWORD);
    assert.ok(valid, "Node should verify its own hash");

    // The fixture is committed: only (re)write it when missing or no longer valid.
    if (existsSync(NODE_HASH_FILE) && (await verify(readFileSync(NODE_HASH_FILE, "utf-8").trim(), FIXTURE_PASSWORD))) {
      return;
    }
    mkdirSync(FIXTURE_DIR, { recursive: true });
    writeFileSync(NODE_HASH_FILE, nodeHash, "utf-8");
  });

  it("verifies a Java-produced hash if present", async () => {
    if (!existsSync(JAVA_HASH_FILE)) {
      return; // Java test hasn't run yet
    }

    const javaHash = readFileSync(JAVA_HASH_FILE, "utf-8").trim();
    assert.match(javaHash, /^\$argon2id\$v=19\$/);

    const valid = await verify(javaHash, FIXTURE_PASSWORD);
    assert.ok(valid, "Node should verify a Java-produced hash");

    const invalid = await verify(javaHash, "wrong-password");
    assert.ok(!invalid, "Wrong password should not verify");
  });

  it("verifies the fixture account password format", async () => {
    const fixtureHash = await hash("fixture:no-login", ARGON2_OPTIONS);
    const valid = await verify(fixtureHash, "fixture:no-login");
    assert.ok(valid);
  });
});
