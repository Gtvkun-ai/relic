/**
 * Identity chịu trách nhiệm account, authentication và RBAC.
 *
 * <p>Public API của module hiện chỉ expose {@code IdentityContext} để module Cart/Ordering
 * lấy actorId mà không phụ thuộc vào JWT/Spring Security implementation.</p>
 */
@org.springframework.modulith.ApplicationModule(displayName = "Identity")
package com.relic.identity;
