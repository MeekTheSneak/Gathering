package dev.gathering.neoforge.test;

import dev.gathering.Gathering;
import java.lang.annotation.ElementType;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/**
 * Finds every {@link GameTest} there is and hands it to 1.21.1, whose tests are methods rather than things in a
 * registry.
 * <p>Read out of what the loader wrote down about the mod's classes, exactly as the newer Minecraft's are. One that
 * cannot be run as written - private, or wanting something other than the helper - stops the server here, by name.
 */
@SuppressWarnings("removal") // The bus: a loader old enough to need it said is still one this runs on.
@EventBusSubscriber(modid = Gathering.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class GameTests {

    private GameTests() {
    }

    @SubscribeEvent
    public static void onRegisterTests(RegisterGameTestsEvent event) {
        event.register(GameTests.class);
    }

    /** Asked for by the game, which runs whatever comes back. */
    @GameTestGenerator
    public static Collection<TestFunction> all() {
        Map<String, TestFunction> found = new TreeMap<>();
        ModList.get().getModFileById(Gathering.MOD_ID).getFile().getScanResult()
                .getAnnotatedBy(GameTest.class, ElementType.METHOD)
                .map(marked -> methodOf(marked.clazz().getClassName(), marked.memberName()))
                .forEach(method -> {
                    GameTest test = method.getAnnotation(GameTest.class);
                    String name = (method.getDeclaringClass().getSimpleName() + "." + method.getName())
                            .toLowerCase(Locale.ROOT);
                    if (found.put(name, new TestFunction(test.batch(), name, Gathering.id(test.template()).toString(),
                            test.timeoutTicks(), 0L, true, running(method))) != null) {
                        throw new IllegalStateException("Two in-world tests are both " + name);
                    }
                });
        return found.values();
    }

    /** The method the loader wrote down, by its name and what it takes, written the way the class file has it. */
    private static Method methodOf(String className, String described) {
        String name = described.substring(0, described.indexOf('('));
        try {
            Method method = Class.forName(className).getDeclaredMethod(name, GameTestHelper.class);
            int how = method.getModifiers();
            if (!Modifier.isPublic(how) || !Modifier.isStatic(how) || method.getReturnType() != void.class) {
                throw new IllegalStateException("An in-world test has to be public, static and void: " + method);
            }
            return method;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Not an in-world test: " + className + "." + described, e);
        }
    }

    private static Consumer<GameTestHelper> running(Method method) {
        return helper -> {
            try {
                method.invoke(null, helper);
            } catch (InvocationTargetException e) {
                // What the test itself threw, as it threw it: that is how the game tells a failure from a fault.
                if (e.getCause() instanceof RuntimeException said) {
                    throw said;
                }
                if (e.getCause() instanceof Error said) {
                    throw said;
                }
                throw new IllegalStateException(e.getCause());
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        };
    }
}
