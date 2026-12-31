package dev.gathering.neoforge.test;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A method that is an in-world test.
 * <p>Our own. Minecraft had one until its tests became things in a registry, and Fabric's API still does; NeoForge
 * leaves each test to be registered by hand, which for eight hundred of them is a list somebody forgets to add to
 * and a test that never runs with nothing to say so. {@link GameTests} finds everything marked with this.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface GameTest {

    /** What it is run in: a structure of this mod's, by name. */
    String template();

    /** How long it may take before it has failed. */
    int timeoutTicks() default 100;

    /** Tests of one batch run beside one another, and never beside another batch's. */
    String batch() default "default";
}
