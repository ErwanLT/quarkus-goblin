package io.quarkiverse.goblin.it;

import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.quarkiverse.goblin.runtime.AssaultEngine;
import io.quarkiverse.goblin.runtime.GoblinConfig;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;

@QuarkusTest
public class GoblinIntegrationTest {

    @Inject
    AssaultEngine engine;

    @Inject
    GoblinConfig config;

    @Test
    public void testHelloEndpointWorks() {
        RestAssured.given()
                .get("/api/hello")
                .then()
                .statusCode(200)
                .body(equalTo("hello from Goblin test app"));
    }

    @Test
    public void testConfigIsLoaded() {
        assertNotNull(config, "Config should be injected");
        assertTrue(config.enabled(), "Goblin should be enabled by default");
    }

    @Test
    public void testAssaultConfigDefaults() {
        assertNotNull(config.assault(), "Assault config should be present");
        assertNotNull(config.assault().latency(), "Latency config should be present");
        assertTrue(config.assault().latency().minMilliseconds() >= 0, "Min latency should be >= 0");
        assertTrue(config.assault().latency().maxMilliseconds() > 0, "Max latency should be > 0");
    }

    @Test
    public void testTargetConfigDefaults() {
        assertNotNull(config.target(), "Target config should be present");
        assertTrue(config.target().level() >= 0 && config.target().level() <= 100,
                "Level should be between 0 and 100");
    }

    @Test
    public void testEngineActivation() {
        engine.setActive(true);
        assertTrue(engine.isActive(), "Engine should be active after setting active=true");
        assertTrue(engine.shouldAssault(), "Engine should assault when active with level 100");
    }

    @Test
    public void testEngineDeactivation() {
        engine.setActive(false);
        assertFalse(engine.isActive(), "Engine should not be active after setting active=false");
        assertFalse(engine.shouldAssault(), "Engine should not assault when inactive");
    }

    @Test
    public void testAssaultHistoryRecording() {
        engine.setActive(true);
        engine.recordAssault("SampleResource.hello", "latency");
        assertFalse(engine.getHistory().isEmpty(), "History should not be empty after recording");
        AssaultEngine.AssaultRecord record = engine.getHistory().getLast();
        assertTrue(record.method().equals("SampleResource.hello"));
        assertTrue(record.type().equals("latency"));
    }
}
