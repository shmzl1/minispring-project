# 阶段一 · 设计与测试计划

## 问题模型

业务开发者显式登记服务类，由容器按需装配依赖、管理实例和回调，通过接口统一增加日志与耗时。场地登记人员需要保存活动、取得回执并通知负责人；图书室需要按身份与图书状态处理借还、记录成功借阅并通知、审计。两套应用均为单线程内存模型，邮件与短信均模拟。范围为全部必做、命令队列和编译目录扫描；排除数据库、HTTP、真实网关、类代理和 JAR 扫描。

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

## 结构模型与并行接口

两个 demo 分别依赖 core；tests 的测试类可引用三个模块。core 仅使用 JDK，业务类只依赖框架公开 API 和注解。服务、策略、发布器和监听器由容器管理。Book、请求、借阅记录和事件是普通领域数据。

| 模块与包 | 接口归属与交接 |
|---|---|
| core · `edu.course.minispring` | A 维护 Context、BeanDefinition、BeanFactory 和统一注册表；MiniApplicationContext 实现 Context。B 实现 MetricsBeanFactory(BeanFactory delegate)，以 getBeanAccessStats() 返回 BeanAccessStats。外部 getBean 经装饰器再进入底层，包括状态检查失败；内部解析直接调用底层。 |
| 同包 · A/C | C 实现 ScopedBeans（实现类 DefaultScopedBeans，无参构造）并路由到两种 Scope。A 调用 get(definition, constructTarget, proxies)，传入只负责构造和递归注入的 Supplier。返回值是可注入、可对外提供的最终引用。单例缓存及销毁顺序只由 C 管理。 |
| 同包 · B/C | B 实现 ProxyFactory（实现类 JdkProxyFactory，无参构造）。C 在原始目标完成初始化后调用 wrapIfNeeded(target)，获取代理或原对象，再保存成功单例的两个引用。 |
| core · `edu.course.minispring.annotation` | A 维护 @Qualifier、@Component；B 维护 @Monitored；C 维护 @Init、@Destroy。均为运行时注解。 |
| venue · `edu.course.venue` | B 实现 VenueOperations 的 reserve 和 getRegisteredCount。场地模块独立装配本模块的模拟通知实现。 |
| library · `edu.course.library` | D 维护 LibraryOperations、BorrowerType，C 维护 BorrowEventPublisher、BorrowSucceededEvent 与 NoticeSender。D 在成功写入记录后调用一次 `publish(BorrowSucceededEvent)`。事件携带 borrowerId、borrowerType、bookId、loanDays。C 同步通知并审计，测试以 borrowerId 作为模拟收件人。 |
| tests · `edu.course.tests` | 各成员在 minispring-tests/src/test/java 下用独立的 *Test 类编写对应编号的用例。可用接口替身独立测试，跨模块装配待相关 PR 合入后运行。 |

### A 的实现与对接

`MiniApplicationContext` 统一处理注册、扫描、启动、获取和关闭。外部的两种 getBean 都先到统计装饰器，底层工厂检查 RUNNING 状态。递归构造依赖时直接调用底层解析方法，计数可反映调用方实际发起的请求。

`DefaultBeanFactory` 读取定义、跟踪当前创建路径，通过唯一 public 构造器创建注册表指定的类型。按类型查找先选注册实现类，拿到对外引用后再检查是否可赋给请求类型，以便报告具体类与 JDK 代理不兼容的错误。单例身份和销毁顺序交给同一份 ScopedBeans 管理。这样在增加业务类时只需登记定义，代价是构造器和类型问题在首次创建时才能发现。

显式注册和目录扫描都写入 `BeanDefinitionRegistry`。一次扫描中的名称冲突会使整批定义放弃写入，保留扫描前的注册表。扫描器只加载类元数据，构造、初始化和代理都由取用时的同一路径触发。

B、C 的实现合入后，可使用下面的装配表达式。四个参数分别提供作用域、代理、装饰器构造方法和该装饰器的快照方法。组员按原定接口和构造方法实现即可。当前分支的测试在相同位置注入测试替身。

```java
new MiniApplicationContext(new DefaultScopedBeans(), new JdkProxyFactory(),
        MetricsBeanFactory::new, MetricsBeanFactory::getBeanAccessStats)
```

## 执行模型

1. A 的 register 或 scan 在 NEW 状态向同一注册表写入定义。start 转 RUNNING。首次外部 getBean 经 B 的统计装饰器进入底层工厂，选定义后进入 C 的作用域；命中单例时直接返回最终引用。
2. 缓存未命中时，A 的创建回调记录路径、读取唯一 public 构造器，递归解析各参数并构造目标。A→B→A 报完整路径，finally 恢复路径。C 校验受管回调签名，在原始目标上执行 @Init，再生成代理并登记成功单例。若初始化已成功，但代理创建失败或作用域在创建中关闭，立即销毁待登记的单例并报告原错误。prototype 每次执行创建流程。
3. 每次代理调用独立推进 MethodInvocation。被监控的借阅实现依次经过日志进入、开始计时、模板调用状态对象及借期策略、写记录和发布事件、结束计时、日志退出。通知监听器通过 NoticeSender 调模拟邮件或短信适配器。业务抛异常时两层 finally 执行，调用者收到原异常。
4. close 进入关闭状态，逆序对已成功创建的单例原始目标调用 @Destroy，个别失败继续并报告。清除引用，再次 close 安全；prototype 的释放归调用方。

## 验收计划

以下均为待开发用例。业务验收对照任务书 B01–B07、V01–V02、L01–L08。

| 编号 | 成员 | 操作与预期 |
|---|---|---|
| T01 | A 黄钧 | 注册后按名和业务接口均可获取 |
| T02 | C 唐丞杰 | singleton 的构造和初始化各一次，两次请求引用相同 |
| T03 | C 唐丞杰 | prototype 两次构造得到不同引用，各初始化一次 |
| T04 | A 黄钧 | A(B) 构造器收到正确依赖，单例 B 得以复用 |
| T05 | A 黄钧 | 两个同类型候选且无限定时报歧义 |
| T06 | A 黄钧 | 精确限定成功；限定名缺失、类型不兼容分别失败 |
| T07 | A 黄钧 | A→B→A 含完整路径，失败后创建标记复位 |
| T08 | C 唐丞杰 | 计数并记录回调顺序，单例逆序销毁，重复 close 不重复释放 |
| T09 | B 刘子恒 | log-enter → timer-start → target → timer-end → log-exit，目标一次 |
| T10 | B 刘子恒 | 目标抛运行时异常，检查异常身份与两层退出轨迹 |
| T11 | B 刘子恒 | 经业务接口注入仍增强，按代理实现类获取时报类型错误 |
| T12 | B 刘子恒 | 两次外部成功、一次失败，快照为 3/2/1，原异常传播 |
| T13 | B 刘子恒 | 一次外部获取触发递归装配，只计一次；代理和作用域语义保留 |
| T14 | B 刘子恒 | V01 登记 A-801/教学楼 201，记录、回执、发送给小林的内容及次数正确；V02 两次获取同一代理 |
| T15 | D 吴越 | L01–L05 核对借期、三状态借还、拒绝前后记录数与事件数 |
| T16 | C 唐丞杰 | 一次成功令通知、审计各收到一次；拒借不发布 |
| T17 | C 唐丞杰 | 适配器转发收件人、完整消息且只调用一次；L08 将 false 映射为明确异常 |
| T18 | D 吴越 | L06 经接口代理借阅，目标一次；L07 换装短信仍发送一次，核对收件人与消息，并回归邮件装配 |

**补充异常。** A 验证重复名称立即失败且保留旧定义、多个 public 构造器报错，补测未注册依赖及启动前/关闭后获取。B 验证需增强但无接口时报错、未标方法无增强。C 验证一个销毁回调失败仍清理剩余单例，prototype 无自动销毁。D 验证 AVAILABLE 和 MAINTENANCE 归还均拒绝。

**选做 A（D）。** 入队借阅、重复借阅、归还、再次借阅，断言按序得到成功/失败/成功/成功，最终 BORROWED、两条记录、两次成功事件。

**选做 B（A）。** 包及子包的直接 @Component 类默认单例；断言扫描只注册定义，首次获取才注入、初始化并增强，与显式注册一致。混合来源同名报错，start 后扫描报错。

## 后续交付

各成员在 PR 附上对应测试、复现命令、实际输出、模式的关键方法和取舍，分别提供个人总结。A 汇总十一处必做模式、四张核心图、两条设计决策与 AI 使用说明，按实际完成情况填贡献率。两套业务完成后补 README 的业务命令与限制，干净构建后再制作最终 DOCX 和 ZIP。
