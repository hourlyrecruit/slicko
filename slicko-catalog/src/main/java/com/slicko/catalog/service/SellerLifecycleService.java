
package com.slicko.catalog.service;

import com.slicko.catalog.messaging.event.SellerLifecycleEvent;

public interface SellerLifecycleService {

    void handleSellerApproved(SellerLifecycleEvent event);

    void handleSellerSuspended(SellerLifecycleEvent event);

    void handleSellerReinstated(SellerLifecycleEvent event);
}
