/** V15: Analytics sở hữu outbox, event log và read model. Không được sửa đơn hàng/tồn kho. */
@org.springframework.modulith.ApplicationModule(
        displayName = "Analytics",
        allowedDependencies = {"catalog", "identity", "ordering::events"}
)
package com.relic.analytics;
