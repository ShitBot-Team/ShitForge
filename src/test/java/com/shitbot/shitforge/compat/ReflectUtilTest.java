package com.shitbot.shitforge.compat;

import org.junit.Test;

import java.lang.reflect.Method;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;

public class ReflectUtilTest {

    public static final class Target {
        public String echo(String value) { return value; }
        public void boom() { throw new UnsupportedOperationException("boom"); }
    }

    @Test
    public void invokeSwallowsFailuresButInvokeOrThrowPropagatesThem() {
        Method boom = ReflectUtil.findMethod(Target.class, "boom");
        assertNull(ReflectUtil.invoke(boom, new Target()));
        try {
            ReflectUtil.invokeOrThrow(boom, new Target());
            fail("expected the original runtime exception to propagate");
        } catch (UnsupportedOperationException expected) {
            assertEquals("boom", expected.getMessage());
        }
    }

    @Test
    public void invokeOrThrowReturnsValueAndRejectsMissingMethod() {
        Method echo = ReflectUtil.findMethod(Target.class, "echo", String.class);
        assertEquals("ok", ReflectUtil.invokeOrThrow(echo, new Target(), "ok"));
        try {
            ReflectUtil.invokeOrThrow(null, new Target());
            fail("expected IllegalStateException for a missing method");
        } catch (IllegalStateException expected) {
            // expected
        }
    }
}
