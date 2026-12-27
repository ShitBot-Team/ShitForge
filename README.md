# ShitForge

参考 `FlexForge` 重构设计的轻量级跨版本 RPG 锻造插件（不包含 Web 编辑器），面向 **Minecraft 1.7.10 – 26.3**（含 Spigot / Paper / Purpur / Folia）。

## 特性

- **全版本兼容（1.7.10 – 26.3）**
  - Java 8 字节码（`--release 8`），可在 Java 8 / 11 / 17 / 21 / 25 运行。
  - 同时解析经典版本号（`1.7.10`–`1.21.11`）与年份版本号（`26.1`–`26.3+`）。
  - 双向材质兼容：同一份 YAML 可使用扁平化材质名（如 `GRAY_STAINED_GLASS_PANE`）或旧版 `STAINED_GLASS_PANE:7`；`BARRIER` 在 1.7.10 自动降级。
  - 规避 `InventoryView` 在 1.21 由抽象类改为接口导致的 `IncompatibleClassChangeError`。
  - 1.9+ `getStorageContents` / `getItemInMainHand` 与 1.7.10–1.8.8 `getContents` / `getItemInHand` 自动适配（反射结果静态缓存）。
  - 1.7.10–1.13.2 自动安全截断 32 字符标题，1.14+ 支持完整标题及 `CustomModelData`，1.16+ 支持 `&#RRGGBB` 十六进制颜色。
  - 强制 UTF-8 `loadFromString` 读取 YAML，解决 Windows/Linux 跨平台中文乱码。
  - 完整适配 Folia `AsyncScheduler` / `GlobalRegionScheduler` / `EntityScheduler`。
- **RPG 插件适配（优先直连 API，缺失 Java 8 依赖时使用缓存反射）**
  - 物品库：
    - 原版 `minecraft:` / `mc:`（支持 `ID:data` 与扁平化材质名）
    - **MythicMobs 5.x & 4.x** `mm:` / `mm-`（自动识别版本：v4 直连 API，v5 缓存反射）
    - **NeigeItems** `ni:` / `ni-`（直连 API）
    - **ItemsAdder** `ia:` / `itemsadder:`（直连 API）
    - **MMOItems** `mmo:` / `mmoitems:`（格式 `mmo:TYPE:ID`，缓存反射）
    - **Oraxen** `ox:` / `oraxen:`（缓存反射）
    - **Nexo** `nx:` / `nexo:`（缓存反射）
    - **CraftEngine** `ce:` / `craftengine:`（缓存反射）
    - **SX-Item** `sxi:` / `sxitem:`（缓存反射）
  - 经济与变量：
    - **Vault** `cost.money`（直连 API，兼容 XConomy / EssentialsX / CMI 等）
    - **PlayerPoints** `cost.points`（直连 API）
    - **CoinsEngine** `cost.currencies.coinsengine:<id>`（缓存反射）
    - **PlaceholderAPI**（直连 API，同时注册 `%shitforge_recipe_count%`、`%shitforge_max_page%`、`%shitforge_recipe_exists_<id>%`）
- **性能与异步设计**
  - 配置读取/重载全程异步，解析完成构造不可变 `ConfigSnapshot` 并原子切换，读取零锁。
  - `ItemRef`、槽位表达式、告警去重、`Material` 解析及配方聚合材料全部按快照预缓存。
  - 单次 GUI 打开仅读取一次背包内容与货币余额；材料统计采用单遍扫描。
  - 单遍 `O(n)` 占位符替换与颜色快路径，减少临时对象分配。
  - 锻造事务在主线程/实体线程内原子锁保护，失败自动回滚背包快照与所有已扣货币；事务审计日志通过异步队列线程写入磁盘。
- **双层完全可配 GUI & 动态独立页命令**
  - 第一层 `gui/main.yml`：成品 Lore 直接展开全部材料与货币状态。
  - 第二层 `gui/forge-default.yml` + `recipe-guis/<配方>.yml`：单配方差量覆写。
  - 自动按配方最大 `page` 动态注册 `/forge1`..`/forgeN`（支持 `Paper` `Bukkit.getCommandMap()` 直连 API 与 `Spigot`/`CraftServer` 缓存反射回退）。

## 命令与权限

```text
/forge                    打开第一层锻造台
/forge open [配方ID]      打开主界面或指定配方
/forge reload             异步重载配置（管理员）
/forge check              异步校验配方、GUI 槽位、物品 ID 与经济状态（管理员）
/forge debug              识别手中物品匹配的配方物品库 ID（管理员）
/forge providers          查看当前版本与各插件适配状态（管理员）
/forge1 .. /forgeN        动态生成的固定页入口（别名 dz1 .. dzN）
```

权限：`shitforge.use`（默认全员）、`shitforge.admin`（默认 OP）。

## 构建

```bash
mvn clean package
```

输出：`target/ShitForge-1.0.0.jar`（所有第三方依赖均为 `provided`，成品 JAR 极轻量）。

## 许可证

[AGPL-3.0](LICENSE)
