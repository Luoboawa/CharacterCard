# CharacterCard 1.0.1 角色卡

适用于 Java 25、Paper 26.4 及基于 Folia 26.4 的 Shiroha。界面使用游戏原版 Dialog，无须客户端模组或资源包。每个游戏 UUID 对应一个角色。创建自愿，无审核，允许重名。

## 从 1.0.0 升级

停服后备份 plugins/CharacterCard 目录，用新版 JAR 替换旧版，保留 cards.db 和 config.yml。档案采用单个多行文本块，缩小资料行距。已移除独立的“角色”字段及对应变量，保留“职业”。旧数据库中原有的 role 列会保留，插件不再读取或改写它。使用旧角色变量的菜单请移除该引用。

## 安装

把 CharacterCard-1.0.1.jar 放进子服 plugins 目录并重启。若有其他角色卡插件，请先核对插件名称和 /card 指令是否冲突。SQLite 使用核心提供的驱动，数据库在 plugins/CharacterCard/cards.db。无需 MySQL。备份时建议停服后复制整个 CharacterCard 文件夹。

LuckPerms 与 PlaceholderAPI 均为可选插件。游戏内输入 /card 打开界面。界面按钮仅当前玩家可以使用，打开新页面后旧按钮失效。按钮十分钟后过期，可重新打开。

## 玩家指令

| 操作 | 用法 |
| --- | --- |
| 我的档案 | `/card` |
| 创建 | `/card create` |
| 编辑资料 | `/card edit` |
| 重新设置身高 | `/card height` |
| 查看其他玩家 | `/card view 游戏账号` 或潜行右键玩家 |
| 关系管理 | `/card relation` |
| 收到的申请 | `/card request` |

查找时使用 Minecraft 游戏账号。角色姓名允许重复，档案同时显示账号。可以查阅已创建档案的离线玩家。资料对其他有查看权限的玩家可见，建议只填写虚构角色资料。

姓名必填，最多 16 字。性别、年龄、种族、职业均为自由文本，分别最多 12、12、16、20 字。人物简介最多 20 字。背景故事最多 100 字，在详情页点击“背景故事”单独打开。身高须为 140 至 210 的整数，单位为厘米。输入不符合要求时会提示原因，需要重新打开表单。

姓名、身高分别从创建时起算 24 小时冷却。修改简介等其他资料不会刷新冷却。姓名在冷却期间只读，身高从独立页面设置。明确重新提交相同身高也会应用并重新计时。

## 身高与其他插件

以 180 cm 为默认基准。按身高除以 180，使用原版 minecraft:scale 属性上独立的 charactercard:height 乘法修饰器。162 cm 对应 0.9 倍，180 cm 移除本插件的修饰器。属性基础值以及其他插件的修饰器均保留，所以多个插件的缩放会叠加。实际模型缩放也会改变碰撞箱。

只在创建时或本人确认设置身高时应用。原版持久修饰器可以随玩家数据保存。登录、重生、传送、重载配置、普通资料修改和恢复权限都不会主动补写缩放或提醒玩家重设。若其他插件移除了修饰器，档案仍显示填写的身高。撤销总权限、撤销身高权限或重置档案会清理本插件的修饰器，离线玩家下次上线才可清理。卸载前如需移除已有的持久缩放，先让玩家在插件启用时撤权上线或将身高设回 180。

## 人物关系

双方先创建角色卡。打开对方档案，选择“申请建立关系”。例如在“对方是我的”填“妹妹”，在“我是对方的”填“姐姐”。称呼各最多 12 字，可添加 40 字留言。对方同意后，双方档案显示各自的称呼。未同意的申请不会作为公开关系展示。

可查看收件、发件、撤回、拒绝、暂时忽略、停止接收新申请。忽略会保留待办。单方面即可解除已建立的关系。每对玩家同时只允许一条关系或申请。申请保存在 SQLite 中，默认每人每 60 秒可发起一次。关系按 UUID 关联，姓名修改不影响关系。

## 权限和违规处理

| 节点 | 默认 | 功能 |
| --- | --- | --- |
| charactercard.use | 所有人 | 角色卡总开关 |
| charactercard.create | 所有人 | 自愿创建角色 |
| charactercard.edit | 所有人 | 普通编辑及进入身高修改 |
| charactercard.view | 所有人 | 查看他人档案 |
| charactercard.height | 所有人 | 设置模型身高 |
| charactercard.relation | 所有人 | 发起和处理关系申请 |
| charactercard.admin | OP | 管理档案、查看隐藏资料、删除关系、重置档案 |
| charactercard.reload | OP | 重载配置 |

发现违规信息，可在 LuckPerms 使用以下命令，将 Steve 换成玩家账号。

```text
/lp user Steve permission set charactercard.use false
```

停用后禁止普通使用，向其他人隐藏档案、关系及本插件变量内容，保留资料供管理员处理。已打开的页面无法收回已显示的文字。在线玩家每 40 tick 检查一次权限。离线时可监听当前子服 LuckPerms 的个人无上下文权限节点变更。其他权限插件、跨服同步、继承组和情境权限变更，以玩家上线后的实际权限检查为准。

清理违规资料后恢复默认权限。

```text
/lp user Steve permission unset charactercard.use
```

仅禁止编辑可设置 charactercard.edit 为 false，这不会隐藏已有内容。关系操作有独立节点。管理员权限独立于普通权限，请勿授予普通玩家。

## 管理员指令

- `/card admin` 按游戏账号查找并管理档案。
- `/card admin edit Steve` 修改资料，包括冷却中的姓名。不替玩家修改身高。改名会重新开始姓名冷却。
- `/card admin relation Steve` 管理关系和申请。管理员可删除记录，不能替玩家同意申请。
- `/card admin reset Steve` 二次确认后彻底删除档案、所有关系及申请，无法恢复。
- `/card reload` 重载 config.yml，支持控制台。其余命令在游戏内使用。

## 可选变量

安装 PlaceholderAPI 后，本插件提供以下变量。

```text
%character_name%  %character_gender%  %character_age%
%character_job%   %character_race%
%character_height%  %character_bio%   %character_story%
%character_id%
```

height 为填写的厘米数，id 为 UUID。变量可能包含玩家输入的文本，勿直接拼入管理命令或具有执行能力的模板。

## 构建和测试

使用 JDK 25 和 PowerShell 7。Libraries 指向含 Paper 或 Shiroha 26.4 API、Adventure 等依赖的目录。编译时提供 PlaceholderAPI 以及 LuckPerms API 5.4。成品不打包这些依赖。

```powershell
./build.ps1 -Libraries E:/runtime/libraries -PlaceholderApi E:/deps/PlaceholderAPI.jar -LuckPermsApi E:/deps/api-5.4.jar
```

构建产物在 build/CharacterCard-1.0.1.jar。源码包 tests 目录有独立 Java 测试程序。

- StorageTest 使用插件和 SQLite JDBC，检查字段边界、重复姓名、独立冷却、双向关系、持久化、隐藏和重置。
- DialogTest 使用 26.4 服务端运行库、Mockito 5.21.0 及其依赖，通过测试类加载器从 build 目录加载插件。运行测试时不要把插件加入父类加载器。测试模拟玩家及调度器，使用真实 Dialog 编解码器、点击回调管理器和属性实例。
- OfflineTest 另需 LuckPerms API 5.4 和 JetBrains annotations，使用模拟个人权限事件检查 SQLite 可见状态变化。

已在 Shiroha 26.4 和 Paper 26.4 的离线运行库中验证主要界面。没有启动正式服务器，未实测真人双端联机、跨版本客户端、实际权限插件及变身插件共存。上线前建议用两个测试账号核对相互申请、撤权和第三方缩放效果。
