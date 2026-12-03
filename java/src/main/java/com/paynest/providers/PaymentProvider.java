package com.paynest.providers;

import com.paynest.domain.Transaction;

/**
 * An upstream payment processor (PSP). Not to be confused with
 * {@link com.paynest.payment.PaymentMethod}: a PaymentMethod is HOW THE CUSTOMER PAYS (card, EFT,
 * wallet...), a PaymentProvider is WHO PROCESSES the attempt on PayNest's behalf.
 */
public interface PaymentProvider {

    /** Stable id used by configuration, rules and audit lines, e.g. "PROVIDER_A". */
    String getName();

    /**
     * Attempts to process the transaction through this provider.
     *
     * @return success, or the typed reason the provider refused
     */
    ProcessingResult process(Transaction transaction);

    /** @return true if this provider is currently available for routing */
    boolean isAvailable();
}
