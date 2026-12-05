package com.paynest.providers;

import com.paynest.config.RoutingConfig;

/**
 * Provider A: the low-fee domestic rail (see {@link RoutingConfig#defaults()} for its banks and
 * limits). It is listed first in {@code providerPriority}, so it wins ties with Provider B.
 */
public class ProviderA extends BasePaymentProvider {

    public ProviderA(RoutingConfig config) {
        super(config.getPolicy(RoutingConfig.PROVIDER_A));
    }
}
