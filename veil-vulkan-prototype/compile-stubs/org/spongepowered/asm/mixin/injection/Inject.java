package org.spongepowered.asm.mixin.injection;

import java.lang.annotation.*;

/** Compile-only declaration of Mixin's Inject. Not shipped. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface Inject {
    String[] method();
    At[] at();
    boolean cancellable() default false;
    int require() default -1;
    int expect() default 1;
    int allow() default -1;
    boolean remap() default true;
}
