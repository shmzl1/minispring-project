package edu.course.tests;

import edu.course.minispring.MiniApplicationContext;
import edu.course.tests.components.Greeting;
import edu.course.tests.components.TextSource;
import edu.course.tests.components.nested.ScannedGreeting;
import edu.course.tests.discovery.DiscoveryProbe;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static edu.course.minispring.ScopeType.SINGLETON;
import static org.junit.jupiter.api.Assertions.*;

public class ComponentScanningTest {
    private static final String PACKAGE = "edu.course.tests.components";

    public record Client(Greeting greeting) {}
    public record RequestsImplementation(ScannedGreeting greeting) {}

    // 验证自动扫描和容器启动不会提前触发类初始化，直到首次获取 Bean 时才进行初始化。
    @Test
    void scanAndStartLeaveClassInitializationUntilFirstLookup() {
        try (var ctx = new MiniApplicationContext()) {
            ctx.scan("edu.course.tests.discovery");
            ctx.start();
            assertFalse(DiscoveryProbe.initialized);
            assertInstanceOf(DiscoveryProbe.URLStore.class, ctx.getBean("uRLStore"));
            assertTrue(DiscoveryProbe.initialized);
        }
    }

    // 分别通过自动扫描和手动注册创建两个容器，验证两种方式具有一致的依赖注入、
    // 单例复用、初始化和动态代理效果，并验证 JDK 代理只能按其兼容类型获取和注入。
    @Test
    void scannedAndExplicitDefinitionsShareInjectionInitializationAndExposedProxy() {
        try (var fromScan = new MiniApplicationContext(); var fromRegister = new MiniApplicationContext()) {
            fromScan.scan(PACKAGE);
            fromRegister.register("textSource", TextSource.class, SINGLETON);
            fromRegister.register("scannedGreeting", ScannedGreeting.class, SINGLETON);
            for (MiniApplicationContext context : new MiniApplicationContext[]{fromScan, fromRegister}) {
                context.register("client", Client.class, SINGLETON);
                context.register("requestsImplementation", RequestsImplementation.class, SINGLETON);
                context.start();
            }
            for (MiniApplicationContext context : new MiniApplicationContext[]{fromScan, fromRegister}) {
                Greeting injected = context.getBean(Client.class).greeting();
                assertTrue(Proxy.isProxyClass(injected.getClass()));
                assertSame(injected, context.getBean("scannedGreeting"));
                assertSame(injected, context.getBean(Greeting.class));
                assertEquals("hello:1", injected.greet());
                assertThrows(RuntimeException.class, () -> context.getBean(ScannedGreeting.class));
                assertThrows(RuntimeException.class, () -> context.getBean(RequestsImplementation.class));
            }
        }
    }

    // 验证扫描器只注册直接标注 @Component 且符合实例化条件的具体类，排除未标注的类、抽象类和接口。
    @Test
    void onlyDirectlyAnnotatedConcreteClassesAreRegistered() {
        try (var ctx = new MiniApplicationContext()) {
            ctx.scan(PACKAGE);
            ctx.start();
            assertInstanceOf(TextSource.class, ctx.getBean("textSource"));
            for (String name : new String[]{"unmarkedSource", "abstractSource", "greeting"}) {
                RuntimeException error = assertThrows(RuntimeException.class, () -> ctx.getBean(name));
                assertTrue(error.getMessage().contains(name), error::getMessage);
            }
        }
    }

    // 验证自动扫描与手动注册共用同一个注册表，无论注册顺序如何，重名均抛出异常，
    // 保留原有定义，并保证扫描发生冲突时整批新增定义均不写入。
    @Test
    void mixedDefinitionSourcesRejectDuplicateNamesInEitherOrder() {
        try (var ctx = new MiniApplicationContext()) {
            ctx.register("scannedGreeting", TextSource.class, SINGLETON);
            assertThrows(RuntimeException.class, () -> ctx.scan(PACKAGE));
            ctx.start();
            assertInstanceOf(TextSource.class, ctx.getBean("scannedGreeting"));
            assertThrows(RuntimeException.class, () -> ctx.getBean("textSource"));
        }
        try (var ctx = new MiniApplicationContext()) {
            ctx.scan(PACKAGE);
            assertThrows(RuntimeException.class, () -> ctx.register("textSource", Object.class, SINGLETON));
            ctx.start();
            assertInstanceOf(TextSource.class, ctx.getBean("textSource"));
        }
    }
}
