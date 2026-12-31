package dev.gathering.neoforge.test;

import dev.gathering.Gathering;
import java.lang.annotation.ElementType;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Finds every {@link GameTest} there is and hands it to the game.
 * <p>Read out of what the loader wrote down about the mod's classes rather than from a list, so that writing a test
 * is all there is to having it run. One that cannot be run as written - private, or wanting something other than the
 * helper - stops the server here, by name, instead of being passed over.
 */
@EventBusSubscriber(modid = Gathering.MOD_ID)
public final class GameTests {

    private static Map<Identifier, Method> found;

    private GameTests() {
    }

    @SubscribeEvent
    public static void onRegister(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, functions ->
                all().forEach((name, method) -> functions.register(name, running(method))));
    }

    @SubscribeEvent
    public static void onRegisterTests(RegisterGameTestsEvent event) {
        Map<String, Holder<TestEnvironmentDefinition<?>>> batches = new HashMap<>();
        all().forEach((name, method) -> {
            GameTest test = method.getAnnotation(GameTest.class);
            Holder<TestEnvironmentDefinition<?>> batch = batches.computeIfAbsent(test.batch(), called ->
                    event.registerEnvironment(Gathering.id(called), new TestEnvironmentDefinition.AllOf(List.of())));
            event.registerTest(name, new FunctionGameTestInstance(
                    ResourceKey.create(Registries.TEST_FUNCTION, name),
                    new TestData<>(batch, Gathering.id(test.template()), test.timeoutTicks(), 0, true)));
        });
    }

    private static synchronized Map<Identifier, Method> all() {
        if (found == null) {
            found = new TreeMap<>();
            ModList.get().getModFileById(Gathering.MOD_ID).getFile().getScanResult()
                    .getAnnotatedBy(GameTest.class, ElementType.METHOD)
                    .map(marked -> methodOf(marked.clazz().getClassName(), marked.memberName()))
                    .forEach(method -> {
                        if (found.put(nameOf(method), method) != null) {
                            throw new IllegalStateException("Two in-world tests are both " + nameOf(method));
                        }
                    });
        }
        return found;
    }

    private static Identifier nameOf(Method method) {
        return Gathering.id((method.getDeclaringClass().getSimpleName() + "/" + method.getName())
                .toLowerCase(Locale.ROOT));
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
