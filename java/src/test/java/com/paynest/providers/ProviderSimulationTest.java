package com.paynest.providers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.paynest.config.RoutingConfig;
import com.paynest.routing.RoutingFixture;

class ProviderSimulationTest {

    private final RoutingConfig config = RoutingConfig.defaults();

    @Test
    void acceptsAnAttemptItCanServeAndCountsIt() {
        ProviderA provider = new ProviderA(config);

        ProcessingResult result = provider.process(RoutingFixture.tx("250.00", "FNB"));

        assertTrue(result.successful());
        assertEquals("accepted", result.describe());
        assertEquals(1, provider.getAcceptedCount());
        assertEquals("PROVIDER_A", provider.getName());
    }

    @Test
    void anOutageFailsWithTheTypedReasonAndRecoversWhenSwitchedBackOn() {
        ProviderA provider = new ProviderA(config);
        provider.setAvailable(false);

        ProcessingResult down = provider.process(RoutingFixture.tx("250.00", "FNB"));
        assertFalse(down.successful());
        assertEquals(ProviderFailure.PROVIDER_DOWN, down.failure());
        assertFalse(provider.isAvailable());
        assertEquals(0, provider.getAcceptedCount());

        provider.setAvailable(true);
        assertTrue(provider.process(RoutingFixture.tx("250.00", "FNB")).successful());
    }

    @Test
    void wrongRoutingShowsUpAsADeclineForAnUnsupportedBank() {
        ProcessingResult result = new ProviderB(config).process(RoutingFixture.tx("250.00", "CAPITEC"));

        assertFalse(result.successful());
        assertEquals(ProviderFailure.BANK_NOT_SUPPORTED, result.failure());
    }

    @Test
    void theCeilingIsInclusive() {
        ProviderA provider = new ProviderA(config);

        assertTrue(provider.process(RoutingFixture.tx("50000.00", "FNB")).successful());
        ProcessingResult over = provider.process(RoutingFixture.tx("50000.01", "FNB"));
        assertEquals(ProviderFailure.AMOUNT_ABOVE_LIMIT, over.failure());
    }

    @Test
    void checksRunInAFixedOrderOutageFirst() {
        ProviderA provider = new ProviderA(config);
        provider.setAvailable(false);

        // An unsupported bank AND an oversized amount: the outage is still reported first.
        assertEquals(ProviderFailure.PROVIDER_DOWN, provider.process(RoutingFixture.tx("99999.00", "HSBC")).failure());
    }

    @Test
    void aResultIsEitherSuccessfulOrCarriesAFailure() {
        assertThrows(IllegalArgumentException.class, () -> new ProcessingResult(true, ProviderFailure.PROVIDER_DOWN));
        assertThrows(IllegalArgumentException.class, () -> new ProcessingResult(false, null));
        assertThrows(NullPointerException.class, () -> ProcessingResult.failure(null));
    }
}
