package com.paynest.providers;

import com.paynest.config.RoutingConfig;

/**
 * Provider B: the higher-fee rail with wider bank coverage and a much higher ceiling. It is the
 * default fallback, and the only choice for large amounts and for banks Provider A does not cover.
 */
public class ProviderB extends BasePaymentProvider {

    public ProviderB(RoutingConfig config) {
        super(config.getPolicy(RoutingConfig.PROVIDER_B));
    }
}
