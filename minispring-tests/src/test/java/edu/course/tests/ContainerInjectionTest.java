package edu.course.tests;

import edu.course.minispring.BeanAccessStats;
import edu.course.minispring.MiniApplicationContext;
import edu.course.minispring.annotation.Qualifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static edu.course.minispring.ScopeType.SINGLETON;
import static org.junit.jupiter.api.Assertions.*;

public class ContainerInjectionTest {
    private final ContainerTestComponents components = new ContainerTestComponents();
    private final MiniApplicationContext ctx = components.context;

    public interface Channel {}
    public static class Email implements Channel {}
    public static class Sms implements Channel {}
    public record Recipient(Channel channel) {}
    public record PrefersSms(@Qualifier("sms") Channel channel) {}
    public record MissingQualifier(@Qualifier("missing") Channel channel) {}
    public record WrongQualifier(@Qualifier("other") Channel channel) {}
    public record Left(Right right) {}
    public record Right(Left left) {}

    public static class MultipleConstructors {
        public MultipleConstructors() {}
        public MultipleConstructors(Channel channel) {}
    }

    public static class NoPublicConstructor {
        private NoPublicConstructor() {}
    }

    public static class FailsOnce {
        static int attempts;
        public FailsOnce() {
            if (++attempts == 1) {
                throw new IllegalStateException("first attempt");
            }
        }
    }

    @AfterEach
    void close() {
        ctx.close();
    }

    // 验证注册和启动时不会提前创建对象，按名称和接口获取的是同一个单例，且名称区分大小写。
    @Test
    void t01NameAndInterfaceReturnSameRegisteredBean() {
        ctx.register("email", Email.class, SINGLETON);
        ctx.start();
        assertEquals(0, components.creations);
        Channel byName = assertInstanceOf(Email.class, ctx.getBean("email"));
        assertSame(byName, ctx.getBean(Channel.class));
        assertThrows(RuntimeException.class, () -> ctx.getBean("Email"));
    }

    // 验证构造器能够正确注入容器中的单例对象，且内部递归获取依赖不会额外增加访问统计次数。
    @Test
    void t04ConstructorGetsSameSingletonAndInternalLookupBypassesDecorator() {
        ctx.register("recipient", Recipient.class, SINGLETON);
        ctx.register("email", Email.class, SINGLETON);
        ctx.start();
        Recipient recipient = ctx.getBean(Recipient.class);
        assertEquals(new BeanAccessStats(1, 1, 0), ctx.getBeanAccessStats());
        assertSame(ctx.getBean("email"), recipient.channel());
        assertEquals(new BeanAccessStats(2, 2, 0), ctx.getBeanAccessStats());
    }

    // 验证同一接口存在多个候选 Bean 时，容器抛出歧义异常，并在异常信息中列出候选名称。
    @Test
    void t05TwoCandidatesAreAmbiguous() {
        ctx.register("email", Email.class, SINGLETON);
        ctx.register("sms", Sms.class, SINGLETON);
        ctx.register("recipient", Recipient.class, SINGLETON);
        ctx.start();
        assertThrows(RuntimeException.class, () -> ctx.getBean(Channel.class));
        var ambiguity = assertThrows(IllegalStateException.class, () -> ctx.getBean(Recipient.class));
        assertTrue(ambiguity.getMessage().contains("email"), ambiguity::getMessage);
        assertTrue(ambiguity.getMessage().contains("sms"), ambiguity::getMessage);
    }

    // 验证 @Qualifier 能够按指定名称选择依赖，并在名称不存在或类型不匹配时抛出异常。
    @Test
    void t06QualifierSelectsExactNameAndChecksType() {
        ctx.register("email", Email.class, SINGLETON);
        ctx.register("sms", Sms.class, SINGLETON);
        ctx.register("other", Object.class, SINGLETON);
        ctx.register("prefers", PrefersSms.class, SINGLETON);
        ctx.register("absent", MissingQualifier.class, SINGLETON);
        ctx.register("wrong", WrongQualifier.class, SINGLETON);
        ctx.start();
        assertSame(ctx.getBean("sms"), ctx.getBean(PrefersSms.class).channel());
        var missing = assertThrows(IllegalStateException.class, () -> ctx.getBean(MissingQualifier.class));
        assertTrue(missing.getMessage().contains("missing"), missing::getMessage);
        var wrongType = assertThrows(IllegalStateException.class, () -> ctx.getBean(WrongQualifier.class));
        assertTrue(wrongType.getMessage().contains("other"), wrongType::getMessage);
        assertTrue(wrongType.getMessage().contains(Channel.class.getName()), wrongType::getMessage);
    }

    // 验证循环依赖检测能够输出完整的循环路径，并在每次失败后清理创建路径，保证其他 Bean 正常获取。
    @Test
    void t07ReportsCompletePathAndResetsItBetweenAttempts() {
        ctx.register("left", Left.class, SINGLETON);
        ctx.register("right", Right.class, SINGLETON);
        ctx.register("email", Email.class, SINGLETON);
        ctx.start();
        RuntimeException first = assertThrows(RuntimeException.class, () -> ctx.getBean("left"));
        assertTrue(first.getMessage().contains("left -> right -> left"), first::getMessage);
        RuntimeException second = assertThrows(RuntimeException.class, () -> ctx.getBean("right"));
        assertTrue(second.getMessage().contains("right -> left -> right"), second::getMessage);
        assertInstanceOf(Email.class, ctx.getBean("email"));
    }

    // 验证重复注册同名 Bean 时抛出异常，并保留原来的 Bean 定义，避免被覆盖。
    @Test
    void duplicateRegistrationRetainsOriginalDefinition() {
        ctx.register("sender", Email.class, SINGLETON);
        assertThrows(RuntimeException.class, () -> ctx.register("sender", Sms.class, SINGLETON));
        ctx.start();
        assertInstanceOf(Email.class, ctx.getBean("sender"));
    }

    // 验证构造器所需的依赖未注册时，容器抛出异常，且不会自动补充注册缺失的依赖。
    @Test
    void missingDependencyFailsWithoutImplicitRegistration() {
        ctx.register("prefers", Recipient.class, SINGLETON);
        ctx.start();
        assertThrows(RuntimeException.class, () -> ctx.getBean(Recipient.class));
        assertThrows(RuntimeException.class, () -> ctx.getBean(Channel.class));
    }

    // 验证容器要求 Bean 恰好具有一个 public 构造器，没有或存在多个 public 构造器时均抛出异常。
    @Test
    void rejectsMultipleOrZeroPublicConstructors() {
        ctx.register("multiple", MultipleConstructors.class, SINGLETON);
        ctx.register("private", NoPublicConstructor.class, SINGLETON);
        ctx.start();
        assertThrows(RuntimeException.class, () -> ctx.getBean("multiple"));
        assertThrows(RuntimeException.class, () -> ctx.getBean("private"));
    }

    // 验证单例第一次创建失败后能够重新尝试，失败对象不会进入缓存，创建成功后再次获取则复用已有实例。
    @Test
    void failedSingletonCanBeRetriedUnderSameName() {
        FailsOnce.attempts = 0;
        ctx.register("retry", FailsOnce.class, SINGLETON);
        ctx.start();
        assertThrows(RuntimeException.class, () -> ctx.getBean("retry"));
        Object result = ctx.getBean("retry");
        assertSame(result, ctx.getBean(FailsOnce.class));
        assertEquals(2, FailsOnce.attempts);
    }

    // 验证容器在启动前、运行中和关闭后的操作限制，以及重复关闭的安全性和获取失败时的访问统计。
    @Test
    void registrationAndLookupRespectContextState() {
        ctx.register("email", Email.class, SINGLETON);
        assertThrows(IllegalStateException.class, () -> ctx.getBean("email"));
        ctx.start();
        assertThrows(IllegalStateException.class, () -> ctx.register("sms", Sms.class, SINGLETON));
        assertThrows(IllegalStateException.class, () -> ctx.scan("edu.course.tests.components"));
        ctx.close();
        ctx.close();
        assertEquals(1, components.closes);
        assertThrows(IllegalStateException.class, () -> ctx.getBean(Channel.class));
        assertThrows(IllegalStateException.class, () -> ctx.scan("edu.course.tests.components"));
        assertThrows(IllegalStateException.class, () -> ctx.start());
        assertEquals(new BeanAccessStats(2, 0, 2), ctx.getBeanAccessStats());
    }
}
