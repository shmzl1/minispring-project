# MiniSpring 设计与测试计划

## 问题模型

业务开发者显式登记服务类，由容器按需装配依赖、管理实例和回调，通过接口统一增加日志与耗时。场地登记人员需要保存活动、取得回执并通知负责人；图书室需要按身份与图书状态处理借还、记录成功借阅并通知、审计。两套业务在单线程下使用内存存储和模拟通知。方法增强采用 JDK 接口动态代理。两项选做分别实现内存借还命令队列，以及普通编译目录中指定包和子包的组件扫描。

## 计算模型

| 输入与当前状态 | 输出与状态变化 | 验证 |
|---|---|---|
| RUNNING 下按名称或类型请求 | 精确名称或唯一可赋值实现才命中。缺失、歧义、Qualifier 类型错误或最终代理类型不兼容时抛异常 | T01、T05、T06、T11 |
| 请求定义，单例已成功缓存 | 返回同一最终引用；首次请求或 prototype 请求构造、注入、初始化、生成对外引用；仅成功单例写入缓存 | T02–T04 |
| 递归路径已有当前名称 | 报告完整循环路径，异常退出时弹出路径，不缓存失败对象，之后可以独立获取其他 Bean | T07 |
| 外部按名或类型请求 | 每个完成的请求使 total 加一，按结果使 success 或 failure 加一；total = success + failure | T12、T13 |
| 学生或教师借 AVAILABLE 图书 | 分别借 14 或 30 天，转 BORROWED；追加含用户、图书、借期的记录后发布一次事件 | T15、L01、L02 |
| 借 BORROWED 或 MAINTENANCE 图书 | 拒借，状态、记录数、成功事件数保持原值 | L03、L04 |
| 归还 BORROWED 图书 | 转 AVAILABLE，可再次借出；其他状态归还报错，保留原状态 | L05、补充异常 |

## 结构模型与模块接口

两个 demo 分别依赖 core；tests 的测试类可引用三个模块。core 仅使用 JDK，业务类只依赖框架公开 API 和注解。服务、策略、发布器和监听器由容器管理。图书的状态由 LibraryRepository 按书号保存。借阅记录和事件由业务代码直接创建。

| 模块与包 | 接口归属与交接 |
|---|---|
| core · `edu.course.minispring` | A 维护 Context、BeanDefinition、BeanFactory 和统一注册表；MiniApplicationContext 实现 Context。B 实现 MetricsBeanFactory(BeanFactory delegate)，以 getBeanAccessStats() 返回 BeanAccessStats。外部 getBean 经装饰器再进入底层，包括状态检查失败；内部解析直接调用底层。 |
| 同包 · A/C | C 实现 ScopedBeans（实现类 DefaultScopedBeans，无参构造）并路由到两种 Scope。A 调用 get(definition, constructTarget, proxies)，传入只负责构造和递归注入的 Supplier。返回值是可注入、可对外提供的最终引用。单例缓存及销毁顺序只由 C 管理。 |
| 同包 · B/C | B 实现 ProxyFactory（实现类 JdkProxyFactory，无参构造）。C 在原始目标完成初始化后调用 wrapIfNeeded(target)，获取代理或原对象，再保存成功单例的两个引用。 |
| core · `edu.course.minispring.annotation` | A 维护 @Qualifier、@Component；B 维护 @Monitored；C 维护 @Init、@Destroy。均为运行时注解。 |
| venue · `edu.course.venue` | B 实现 VenueOperations 的 reserve 和 getRegisteredCount。场地模块独立装配本模块的模拟通知实现。 |
| library · `edu.course.library` | D 维护 LibraryOperations、BorrowerType，C 维护 BorrowEventPublisher、BorrowSucceededEvent 与 NoticeSender。D 在成功写入记录后调用一次 `publish(BorrowSucceededEvent)`。事件携带 borrowerId、borrowerType、bookId、loanDays。C 同步通知并审计，测试以 borrowerId 作为模拟收件人。 |
| tests · `edu.course.tests`、`edu.course.library` | 测试位于 `minispring-tests/src/test/java`。单元测试隔离验证各组件，场地、图书与扫描集成测试使用正式容器、作用域和代理。 |

### A 的实现与对接

`MiniApplicationContext` 统一处理注册、扫描、启动、获取和关闭。外部的两种 getBean 都先到统计装饰器，底层工厂检查 RUNNING 状态。递归构造依赖时直接调用底层解析方法，计数可反映调用方实际发起的请求。

`DefaultBeanFactory` 读取定义、跟踪当前创建路径，通过唯一 public 构造器创建注册表指定的类型。按类型查找先选注册实现类，拿到对外引用后再检查是否可赋给请求类型，以便报告具体类与 JDK 代理不兼容的错误。单例身份和销毁顺序交给同一份 ScopedBeans 管理。这样在增加业务类时只需登记定义，代价是构造器和类型问题在首次创建时才能发现。

显式注册和目录扫描都写入 `BeanDefinitionRegistry`。一次扫描中的名称冲突会使整批定义放弃写入，保留扫描前的注册表。扫描器只加载类元数据，构造、初始化和代理都由取用时的同一路径触发。

`new MiniApplicationContext()` 使用以下默认装配。四个参数分别提供作用域、代理、装饰器构造方法和该装饰器的快照方法。独立测试也可在此处传入测试替身。

```java
new MiniApplicationContext(new DefaultScopedBeans(), new JdkProxyFactory(),
        MetricsBeanFactory::new, MetricsBeanFactory::getBeanAccessStats)
```

## 执行模型

1. 仅 NEW 时允许 register 和 scan。start 进入 RUNNING。外部 getBean 先经过统计装饰器，底层工厂检查状态并选定定义。DefaultBeanFactory.resolve 检查当前路径是否已含该名称，再压入名称并调用 scopes.get。即使命中单例缓存，也会在返回时由 finally 弹出本层名称。
2. 单例未命中或请求原型时，作用域调用构造回调。工厂查找唯一 public 构造器，按类型或限定名递归取得依赖。环路 A → B → A 在重复入栈前报错。构造完成后校验生命周期方法，在原始目标上调用 @Init，再生成代理并保存成功单例的两个引用。代理失败时清理已初始化的单例。单例持有构造时注入的原型，后续获取该单例时仍复用这一引用。
3. 每次受 @Monitored 增强的调用独立推进 MethodInvocation，未标注的方法直接调用目标。日志包围计时，目标借阅方法先检查状态，再计算借期、保存记录并发布事件。邮件装配绑定 EmailNoticeSender，短信装配另注册 LegacySmsClient 并绑定 SmsNoticeAdapter。两层 finally 在异常路径依次结束计时、退出日志，原异常向上传播。
4. close 先关闭容器。单例按成功初始化的逆序对原始目标调用 @Destroy，回调失败后继续清理，最终清空实例引用并报告异常。重复关闭安全，原型由调用方释放。

## 验收计划与实测

2026-12-23 在父 POM 所在的工程根目录，使用 Windows 11、Maven 3.9.16、JDK 21.0.10 和 JUnit Jupiter 5.11.4 执行 `mvn clean verify`。默认地区与 ar-EG 两轮各执行 11 个测试类、48 项，全部通过，失败、错误和跳过均为 0。[README](../README.md) 列出逐类结果、场地 4 项、图书 13 项及 ar-EG 全量复验命令。下表保留阶段一验收编号，结合最终实现核对 B01–B07、V01–V02、L01–L08。

| 编号 | 成员 | 操作与预期 |
|---|---|---|
| T01 | A 黄钧 | 注册后按名和业务接口均可获取 |
| T02 | C 唐丞杰 | singleton 的构造和初始化各一次，两次请求引用相同 |
| T03 | C 唐丞杰 | prototype 两次构造得到不同引用，各初始化一次 |
| T04 | A 黄钧 | A(B) 构造器收到正确依赖，单例 B 得以复用 |
| T05 | A 黄钧 | 两个同类型候选且无限定时报歧义 |
| T06 | A 黄钧 | 精确限定成功；限定名缺失、类型不兼容分别失败 |
| T07 | A 黄钧 | A→B→A 含完整路径，失败后创建标记复位 |
| T08 | C 唐丞杰 | 继承的合法回调各执行一次，拒绝非法或重复回调，单例逆序销毁，重复 close 不重复释放 |
| T09 | B 刘子恒 | log-enter → timer-start → target → timer-end → log-exit，目标一次 |
| T10 | B 刘子恒 | 目标抛运行时异常，检查异常身份与两层退出轨迹 |
| T11 | B 刘子恒 | 经业务接口注入仍增强，按目标 Bean 的具体实现类获取时报类型错误 |
| T12 | B 刘子恒 | 两次外部成功、一次失败，快照为 3/2/1，原异常传播 |
| T13 | B 刘子恒 | 一次外部获取触发递归装配，只计一次；代理和作用域语义保留 |
| T14 | B 刘子恒 | V01 登记 A-801/教学楼 201，记录、回执、发送给小林的内容及次数正确；V02 连续两次按接口获取同一代理且统计为 2/2/0 |
| T15 | D 吴越 | L01–L05 核对学生与教师借期、三种状态下的借还规则、归还重借，以及拒借前后的记录数和事件数 |
| T16 | C 唐丞杰 | 一次成功借阅触发一次通知与一次审计。双书集成用例验证同容器分别借出 B1、B2，再归还 B1；渠道用例验证重复和维修拒借不新增事件 |
| T17 | C 唐丞杰 | 适配器转发收件人、完整消息且只调用一次；L08 将 false 映射为明确异常 |
| T18 | D 吴越 | L06 经接口代理借阅，目标一次；L07 换装短信仍发送一次，核对收件人与消息，并回归邮件装配 |

**补充异常。** A 验证重复名称立即失败且保留旧定义、多个 public 构造器报错，补测未注册依赖及启动前/关闭后获取。B 验证需增强但无接口时报错、未标方法无增强。C 验证一个销毁回调失败仍清理剩余单例，prototype 无自动销毁。D 验证 AVAILABLE 和 MAINTENANCE 归还均拒绝。

**选做 A（D）。** 入队借阅、重复借阅、归还、再次借阅，断言按序得到成功/失败/成功/成功，最终 BORROWED、两条记录、两次成功事件。

**选做 B（A）。** 包及子包的直接 @Component 类默认单例；断言扫描只注册定义，首次获取才注入、初始化并增强，与显式注册一致。混合来源同名报错，start 后扫描报错。
