# 唐丞杰 · Issue #3 交付说明

负责 MiniSpring 的单例与原型作用域、初始化与销毁回调，以及图书借阅成功事件、邮件通知和短信适配。 [Issue #3](https://github.com/shmzl1/minispring-project/issues/3)

## 设计与实现

| 模式 | 代码入口 | 设计取舍 |
|---|---|---|
| 策略 | `DefaultScopedBeans.get` | 按定义选择单例或原型策略。单例分别保存原始对象与对外引用，原型每次创建新对象。两种策略共用初始化和代理顺序。 |
| 观察者 | `DefaultBorrowEventPublisher.publish` | D 在写入借阅记录后发布一个事件。通知与审计监听器同步处理该事件。某个监听器失败时继续通知其余监听器，随后抛出首个异常。 |
| 适配器 | `SmsNoticeAdapter.send` | 保留 `NoticeSender` 和 `LegacySmsClient.pushText` 的公开签名。适配器转发收件人与完整消息，并把 `false` 转成 `NoticeDeliveryException`。邮件和短信各使用一套容器配置。 |

受管的回调必须是 public、无参、返回 void 的实例方法。单例在完成初始化并取得对外引用后才入缓存，关闭时按登记逆序清理原始对象。若初始化已经成功，但代理创建失败或创建期间发生关闭，立即销毁待登记的单例。清理异常附到原失败上。原型由调用方管理释放。通知发生在借阅记录写入后，通知失败时记录仍可查询。

## 前置与复现

B 的代理与统计实现 `be8d376` 已通过 `88b50c6` 合入 `main`。本次联调使用 A 的容器 `7b1660d` 和 D 的借阅流程 `a7da653`。借阅联调用例在两项前置均可用时执行。

在含父 POM 的目录运行 C 对应的测试类。

```powershell
mvn -pl minispring-tests -am "-Dtest=ScopedBeansTest,BorrowNotificationTest,SmsNoticeAdapterTest,LibraryNotificationIntegrationTest" "-Dsurefire.failIfNoSpecifiedTests=false" test
```

当 A、D 尚未合入检出的分支时，可用临时克隆复现完整联调。

```powershell
$miniSpringCheck = Join-Path ([IO.Path]::GetTempPath()) ('minispring-c-' + [Guid]::NewGuid().ToString('N'))
git clone --branch feat/scope-lifecycle-notification https://github.com/shmzl1/minispring-project.git $miniSpringCheck
if ($LASTEXITCODE -ne 0) { throw '克隆失败' }
git -C $miniSpringCheck merge --no-commit --no-ff 7b1660d a7da653
if ($LASTEXITCODE -ne 0) { throw '合并联调前置失败' }
Push-Location -LiteralPath $miniSpringCheck
try {
    mvn clean verify
} finally {
    Pop-Location
}
```

JUnit 报告位于 `minispring-tests/target/surefire-reports`。

## 实测与验收

在 Windows 11、Eclipse Adoptium JDK 21.0.7 和 Maven 3.9.16 上运行 `mvn -o -B clean verify`。C 分支单独构建时 19 项通过，缺少 A 或 D 的联调用例有 4 条跳过记录。与 A、D 发布的代码合起来构建后，42 项全部通过。

```text
C 分支
[WARNING] Tests run: 23, Failures: 0, Errors: 0, Skipped: 4
[INFO] BUILD SUCCESS

完整联调
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.118 s -- in edu.course.library.LibraryNotificationIntegrationTest
[INFO] Tests run: 42, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

| 用例 | 实际验证 |
|---|---|
| T02、T03 | 单例复用同一真实 JDK 代理，原型每次得到独立代理。初始化先于代理创建。 |
| T08 | 销毁作用于原始单例，按逆序执行。覆盖重复关闭、单个回调失败后继续清理、代理失败清理、初始化期间关闭及非 public 回调报错。 |
| T16 | 从容器获取真实借阅代理。成功后监听器能读到已保存的记录，通知与审计各执行一次。拒借已借出或维修中的图书不增加记录、通知或审计事件。邮件和短信两套配置均验证。 |
| T17、L08 | 模拟第三方短信只接收一次指定收件人及完整消息。返回 `false` 时抛出可识别的通知失败异常。 |

## 个人总结

作用域既要管理业务拿到的引用，也要管理原始 Bean 的资源。复查时发现，初始化已经成功，代理仍可能失败，因此缓存提交和异常清理需要分别处理。用真实借阅入口同时检查记录、事件和通知，才能验证成功路径的顺序以及拒绝路径的副作用。
