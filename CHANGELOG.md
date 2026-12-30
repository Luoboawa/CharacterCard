# CharacterCard v1.0.1

适用于 Java 25、Paper 26.4 和基于 Folia 26.4 的 Shiroha。客户端无需模组或资源包。

- 统一使用“角色卡”标题，合并档案文本，缩小行距。
- 移除“角色”字段和对应变量，保留“职业”。升级时原数据库中的旧列不会被删除。
- 支持自愿创建、编辑个人档案、双向确认的人物关系、身高缩放和个人权限管理。

## 安装与升级

下载 **CharacterCard-1.0.1.jar**，停服后放入 plugins 目录。升级前备份 plugins/CharacterCard，移出旧版 JAR，保留 cards.db 和 config.yml。重启后在游戏中输入 `/card`。

已通过 Shiroha 26.4 和 Paper 26.4 离线 Dialog 测试及 SQLite 旧库升级测试。尚未验证多人实服和跨版本联机。

JAR 的 SHA-256 校验值为 `a3ed51683ca471f040bbf70ce51a14ddd064f7e782e10e35a9528370fcb7094a`。
