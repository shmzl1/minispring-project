# 刘子恒 · Issue #2 交付说明

实现范围为 MiniSpring 的方法增强、Bean 访问统计和场地登记。对接 A 的容器工厂、C 的作用域管理，验收对应 T09–T14 和 V01–V02。[Issue #2](https://github.com/shmzl1/minispring-project/issues/2)

## 模式与关键方法

| 模式 | 入口 | 实现与取舍 |
|---|---|---|
| 代理 | `JdkProxyFactory.wrapIfNeeded` | 检查实现类上的 `@Monitored`，只拦截经业务接口调用的匹配方法。通过接口注入增强后的引用，无接口的受监控 Bean 在创建时给出明确错误。 |
| 责任链 | `MethodInvocation.proceed` | 每次受监控调用建立一个调用对象。日志拦截器包住计时拦截器，分别在 `finally` 输出退出和耗时。反射调用直接抛出目标方法的原异常。 |
| 装饰器 | `MetricsBeanFactory.getBean` 与 `getBeanAccessStats` | 两个公开查找入口共用计数逻辑。按完成结果更新一次，快照满足总数等于成功数加失败数。把装饰器安装在容器的外部入口，递归依赖由底层工厂处理。 |

`VenueDemo.registerBeans` 注册 `emailNotice` 与 `venueService` 两个单例。`VenueService.reserve` 保存 `活动编号:场地`，把同一条回执交给 `@Qualifier("emailNotice")` 选中的模拟邮件发送器并返回给调用方。

## 功能分支及早期联调记录

以下是早期记录，`-o` 使用当时已缓存的依赖。2026-12-09 使用 Temurin JDK 21.0.12.1、Maven 3.9.16 执行 `mvn -o clean verify`。本分支独立构建成功，6 项通过，依赖真实容器和作用域的 3 项集成测试跳过。隔离目录加入容器分支 `7b1660d` 和作用域分支 `8c24bb4` 后重新执行，32 项全部通过，失败、错误和跳过均为 0。JUnit 报告位于 `minispring-tests/target/surefire-reports`。

```text
Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.029 s -- in edu.course.tests.VenueContainerIntegrationTest
Tests run: 32, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

## 最终验收

2026-12-23 在 Windows 11、JDK 21.0.10、Maven 3.9.16、JUnit Jupiter 5.11.4 下复测。四个类依次通过 4、1、1、3 项，共 9 项，失败、错误、跳过均为 0。其中场地两类共 4 项。以下命令在含父 `pom.xml` 的工程根目录用 PowerShell 执行。

```powershell
mvn -pl minispring-tests -am "-Dtest=JdkProxyFactoryTest,MetricsBeanFactoryTest,VenueServiceTest,VenueContainerIntegrationTest" "-Dsurefire.failIfNoSpecifiedTests=false" clean test
```

| 用例 | 实测结果 |
|---|---|
| T09、T10 | 正常和异常路径均按 `log-enter → timer-start → target → timer-end → log-exit` 执行，目标每次调用一次。异常用例还核对调用方收到的是原异常对象。另覆盖未标注实现方法和受监控 Bean 无接口。 |
| T11 | 接口注入得到代理，具体实现类查找报类型错误。 |
| T12、T13 | 两次成功和一次失败得到 `3/2/1`。真实容器递归装配时只统计外层请求，单例复用代理，prototype 每次返回新的代理。 |
| T14、V01–V02 | 登记 `A-801` 到 `教学楼 201` 后记录数为 `1`，回执为 `场地已登记:A-801:教学楼 201`，模拟邮件给小林发送一次。连续两次按 VenueOperations 接口取得同一代理，统计为 2/2/0。再获取客户端和按名获取服务，统计为 4/4/0。 |

## 场地登记示例

在工程根目录运行 `mvn clean verify`，生成 core 和场地模块的 `target/classes`。将下面的 Java 代码以 UTF-8（无 BOM）保存为与父 `pom.xml` 同级的临时文件 `VenueExample.java`，然后从该目录运行示例。

```java
import edu.course.minispring.*;
import edu.course.venue.*;

class VenueExample {
    public static void main(String[] args) {
        try (Context context = new MiniApplicationContext(new DefaultScopedBeans(), new JdkProxyFactory(),
                MetricsBeanFactory::new, MetricsBeanFactory::getBeanAccessStats)) {
            VenueDemo.registerBeans(context);
            context.start();
            VenueOperations venue = context.getBean(VenueOperations.class);
            System.out.println(venue.reserve("A-801", "教学楼 201", "小林"));
            System.out.println(venue.getRegisteredCount());
            System.out.println(venue == context.getBean("venueService"));
            System.out.println(context.getBeanAccessStats());
        }
    }
}
```

```powershell
java --class-path "minispring-core/target/classes;demo-venue/target/classes" VenueExample.java
```

Windows 类路径以分号分隔，双引号保留整个参数。标准输出依次为

```text
模拟邮件发送给 小林：场地已登记:A-801:教学楼 201
场地已登记:A-801:教学楼 201
1
true
BeanAccessStats[totalRequests=2, successfulRequests=2, failedRequests=0]
```

日志另行输出 `log-enter → timer-start → timer-end → log-exit`，耗时随运行变化。示例按接口和名称各查询一次，共 2 次。V02 集成测试按接口查两次、取客户端一次、按服务名查一次，共 4 次。运行后可删除临时示例文件。全量和 ar-EG 复验命令见 [README](../README.md)。

## 个人总结

这项任务的重点是把增强与统计放在两个不同的边界。代理处理一次业务方法调用的日志和耗时，统计装饰器处理一次外部 Bean 请求。在组装后的容器里用真实代理验证接口注入、单例身份和递归依赖计数，使容器、作用域和业务的交接都有测试证据。

本项交付覆盖 Issue #2 的三种模式、场地登记和 T09–T14 全部验收编号。小组确认的个人贡献率为 25%。[PR #7](https://github.com/shmzl1/minispring-project/pull/7)
