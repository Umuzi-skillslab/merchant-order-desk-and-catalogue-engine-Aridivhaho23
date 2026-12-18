package com.paynest.providers;

import com.paynest.domain.Transaction;

/**
 * An upstream payment processor (PSP). Not to be confused with
 * {@link com.paynest.payment.PaymentMethod}: a PaymentMethod is HOW THE CUSTOMER PAYS (card, EFT,
 * wallet...), a PaymentProvider is WHO PROCESSES the attempt on PayNest's behalf.
 */

public interface PaymentProvider {
    boolean process(Transaction transaction);
    boolean isAvailable();
    String getName();
}