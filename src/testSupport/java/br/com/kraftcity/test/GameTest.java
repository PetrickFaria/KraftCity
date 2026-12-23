package br.com.kraftcity.test;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Declares the vanilla function test and the datapack environment generated for it. */
@Retention(RetentionPolicy.SOURCE)
@Target(ElementType.METHOD)
public @interface GameTest {
    String structure();
    String environment();
    int maxTicks() default 100;
}
