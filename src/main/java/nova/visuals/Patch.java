package nova.visuals;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Connects a static method of Patches to a place in the game, also while the game is running. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@interface Patch {
    enum At {
        /**
         * The start of the method. Arguments: this (unless static), then those of the method.
         * Returns void, or true to skip a void method, or an Object that replaces the result (null lets the game continue).
         */
        HEAD,
        /** Every return. Arguments: this, then the result if there is one. Returns the new result, or void. */
        RETURN,
        /** Before the call. Argument: this. Returns void. */
        BEFORE,
        /** After the call. Argument: this. Returns void. */
        AFTER,
        /** Instead of the call. Arguments: this, then the object and the arguments of the call. Returns its result. */
        REPLACE
    }
    /** The class of the game, such as net.minecraft.client.gui.Hud. */
    String in();
    /** Its method. Add the descriptor when several have the same name. */
    String method();
    At at() default At.HEAD;
    /** For BEFORE, AFTER and REPLACE: class and method of the call, with or without a descriptor. */
    String call() default "";
    /** Another mod may have replaced this place. Then nobody complains that it is not there. */
    boolean maybe() default false;
    /** Which of the matching calls, from 0. All of them by default. */
    int index() default -1;
}
