package com.paynest.checkout;

/** How a routed checkout ended. Named values, like the payment status, read better than true/false. */
public enum RoutedCheckoutOutcome {

    //These are the possible outcomes of a routed checkout.
    /** Risk scored, a provider chosen and accepted the attempt, and the order is now paid. */
    PAID,

    /** The order was already paid, so nothing was routed or charged. */
    ALREADY_PAID,

    /** The order could not be routed (for example its total is not positive). */
    INVALID_ORDER,

    /** Routing found no provider (unsupported bank, or nobody could take it). Nothing was charged. */
    NO_PROVIDER,

    /** A provider was chosen but refused the attempt (for example it went down). Nothing was charged. */
    PROCESSOR_DECLINED,

    /** The provider accepted, but the customer's payment method itself failed. */
    PAYMENT_METHOD_DECLINED
}
