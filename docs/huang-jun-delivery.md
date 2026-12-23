# 黄钧 · Issue #1 交付说明

负责 Bean 注册与查找、构造器注入、容器状态和选做 B 组件扫描。容器通过 `ScopedBeans` 和 `ProxyFactory` 接入作用域、生命周期与代理，对外获取交给统计装饰器。[Issue #1](https://github.com/shmzl1/minispring-project/issues/1) · [功能 PR #5](https://github.com/shmzl1/minispring-project/pull/5)

## 设计与实现

| 设计 | 关键类与方法 | 执行过程与取舍 |
|---|---|---|
| 工厂思想 | `DefaultBeanFactory.resolve`、`construct`、`resolveParameter` | 读取唯一 public 构造器，递归取得各参数，再通过反射构造目标。相比在工厂里为每个业务类编写 new 分支，新增服务只需登记定义。代价是构造器错误和依赖歧义在首次创建时才显现。 |
| 外观模式 | `MiniApplicationContext.register`、`scan`、`start`、`getBean`、`close` | 将分散在注册表、工厂、统计与作用域中的操作集中到 Context。应用自行组装各组件时容易漏接装饰器或重复管理单例，统一入口让两套业务共享相同的状态约束。外观需要维护组件间的装配关系。 |

`NEW` 时，显式注册只记录 Bean 名称、实现类和作用域。启动进入 `RUNNING` 后才允许获取。按名称查找区分大小写，按类型查找要求唯一可赋值实现。构造器参数上的 `@Qualifier` 指定精确名称，工厂检查注册实现类与参数是否兼容，也会在取到最终引用后再次检查类型，防止把 JDK 代理注入具体实现类。

例如，外部请求场地服务时，工厂按限定名递归获取 `emailNotice`。这次内部解析直接走底层工厂，只统计最外层的服务请求。工厂在进入作用域之前检查并记录当前名称，再通过回调提供构造逻辑。命中缓存时无需执行回调。同一创建路径中再次出现该名称时报告完整循环路径，每一层都在 `finally` 中移除本层标记。创建失败后可按原名重试。

## 组件扫描

`ComponentScanner.scan` 遍历包及子包的普通编译目录，读取直接标有 `@Component` 的具体类，按简单名首字符小写生成名称，默认使用单例。扫描和显式注册通过同一个 `BeanDefinitionRegistry` 查重，批量登记有冲突时整批放弃。扫描期间直接创建对象会绕过构造器注入、作用域、初始化及代理，也会破坏按需创建。

## 复现与实测

在含父 `pom.xml` 的工程根目录用 PowerShell 执行。先确认 Maven 使用 JDK 21。

```powershell
mvn -version
mvn -pl minispring-tests -am "-Dtest=ContainerInjectionTest,ComponentScanningTest" "-Dsurefire.failIfNoSpecifiedTests=false" clean test
```

2026-12-23 在 Windows 11、JetBrains JDK 21.0.10、Maven 3.9.16 和 JUnit Jupiter 5.11.4 下复测。两份 Surefire 报告记录 `ContainerInjectionTest` 10 项、`ComponentScanningTest` 4 项，合计 14 项全部通过。这 14 项包含在全量 48 项中。全量及 ar-EG 复验命令见 [README](../README.md)。

```text
[INFO] Tests run: 14, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

| 用例 | 关键断言 |
|---|---|
| T01、T04 | 注册和启动不提前创建对象。按名称和接口取得同一单例，构造器注入复用依赖，递归解析不增加外部计数。 |
| T05、T06 | 歧义错误包含候选名；限定名选中指定实现，名称缺失或类型不符均明确失败。 |
| T07 | 分别从两端重试，错误含 `left -> right -> left` 和 `right -> left -> right`，随后可正常取得无关 Bean。 |
| 五项补充异常 | 重名保留原定义；依赖缺失不自动注册；零个或多个 public 构造器均报错；首次构造失败后第二次成功并复用；启动前、运行中与关闭后的操作遵守状态限制。 |
| 选做 B 的四项测试 | 扫描和启动不触发类初始化；递归扫描与显式注册的注入、初始化和接口代理一致；排除未标注类、抽象类与接口；两种注册顺序下的重名都报错，失败批次不留下部分定义。 |

## 个人总结

把发现、注册和创建分开后，我能在不修改构造流程的情况下接入扫描。调试依赖注入时，注册类型匹配只是第一步，真正注入的是作用域返回的对外引用。通过接口和具体类分别取用同一个增强 Bean，才能检查这个边界。从环的两端各取一次，也能区分“检测到了循环”和“上一次失败后确实清除了路径”。

小组确认的个人贡献率为 25%。
