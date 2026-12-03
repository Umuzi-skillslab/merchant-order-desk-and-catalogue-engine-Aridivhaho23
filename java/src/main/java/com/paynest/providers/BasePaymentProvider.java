package com.paynest.providers;

import java.util.Objects;

import com.paynest.config.ProviderPolicy;
import com.paynest.domain.Transaction;

/**
 * An honest processor simulation. No network is involved; the behaviour is fully defined here:
 * <ol>
 *   <li>if the provider has been switched off, it fails with {@link ProviderFailure#PROVIDER_DOWN};</li>
 *   <li>if it cannot settle with the bank, {@link ProviderFailure#BANK_NOT_SUPPORTED};</li>
 *   <li>if the amount is above its ceiling, {@link ProviderFailure#AMOUNT_ABOVE_LIMIT};</li>
 *   <li>otherwise the attempt is accepted.</li>
 * </ol>
 *
 * <p>The provider enforces its own limits on purpose: if the router ever sends a transaction to the
 * wrong provider, this is where the decline shows up, which is exactly the cost of wrong routing
 * that the business wants to avoid. It reads the same {@link ProviderPolicy} the rules use.
 */
public abstract class BasePaymentProvider implements PaymentProvider {

    private final ProviderPolicy policy;
    private volatile boolean available = true;
    private int acceptedCount;

    protected BasePaymentProvider(ProviderPolicy policy) {
        this.policy = Objects.requireNonNull(policy, "provider policy is required");
    }

    @Override
    public String getName() {
        return policy.providerName();
    }

    @Override
    public boolean isAvailable() {
        return available;
    }

    /** Switches the simulated provider on or off (an outage drill or a test). */
    public void setAvailable(boolean available) {
        this.available = available;
    }

    @Override
    public ProcessingResult process(Transaction transaction) {
        Objects.requireNonNull(transaction, "transaction is required");
        if (!available) {
            return ProcessingResult.failure(ProviderFailure.PROVIDER_DOWN);
        }
        if (!policy.supportsBank(transaction.getBank())) {
            return ProcessingResult.failure(ProviderFailure.BANK_NOT_SUPPORTED);
        }
        if (!policy.withinCeiling(transaction.getAmount())) {
            return ProcessingResult.failure(ProviderFailure.AMOUNT_ABOVE_LIMIT);
        }
        acceptedCount++;
        return ProcessingResult.success();
    }

    /** How many attempts this simulated provider has accepted (handy for demos and tests). */
    public int getAcceptedCount() {
        return acceptedCount;
    }
}
