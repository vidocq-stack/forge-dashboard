package io.vidocq.tools.dashboard.testing;

import io.vidocq.runtime.junit.VidocqTest;
import jakarta.enterprise.inject.Stereotype;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The application of the tests, started once for the whole run: every class carrying the same properties shares one
 * running application and one PostgreSQL of the dev services. The properties are here and nowhere else, so that they
 * cannot drift between classes. The tests never call CodeFloe.
 */
// A stereotype, so that the Vauban processor makes each annotated test class a bean, as for @VidocqTest.
@Stereotype
@Documented
@Inherited
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@VidocqTest(properties = {"vaadin.productionMode=true", "dashboard.collect.enabled=false",
        "OIDC_CLIENT_ID=cid", "OIDC_CLIENT_SECRET=test-secret", "DASHBOARD_PUBLIC_URL=http://localhost:8080"})
public @interface DashboardTest {
}
