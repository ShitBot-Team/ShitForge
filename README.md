# ShitForge

ShitForge 是一个轻量的双层锻造菜单插件，支持 Minecraft 1.7.10 到 26.3（Spigot、Paper、Purpur、Folia）。

玩家输入 `/forge` 后先看到配方列表，每件物品的介绍里直接写明所需材料、拥有数量和费用；点击某个配方后进入该物品单独的锻造界面完成制作。不想手写配置文件的话，可以使用[在线配置编辑器](https://hutuyee.github.io/docs/shitforge/editor.html)在浏览器里修改并导出 ZIP。

## 安装

1. 从 [Releases](https://github.com/ShitBot-Team/ShitForge/releases) 下载 `ShitForge-*.jar`，放进 `plugins/` 目录。
2. 启动服务器，插件会生成默认配置文件和示例配方。
3. 在游戏或控制台执行 `/forge providers`，绿色表示已识别到对应插件，灰色表示未安装或未启用。
4. 把配置好的配方和界面文件放进 `plugins/ShitForge/`，执行 `/forge check` 检查错误，再执行 `/forge reload` 生效。

正式开服前删掉示例文件 `recipes/normal_upgrade_8.yml` 和 `recipe-guis/normal_upgrade_8.yml`。

## 支持的联动插件

以下插件均为可选，装了哪个会自动接入哪个，不装也可以用原版物品锻造：

- 物品库：MythicMobs（4.x / 5.x）、NeigeItems、ItemsAdder、Oraxen、Nexo、MMOItems、CraftEngine、SX-Item
- 经济：Vault（兼容 XConomy、EssentialsX、CMI 等）、PlayerPoints、CoinsEngine
- 变量：PlaceholderAPI（同时提供 `%shitforge_recipe_count%`、`%shitforge_max_page%`、`%shitforge_recipe_exists_<id>%`）

## 常用命令

| 命令 | 权限 | 用途 |
| --- | --- | --- |
| `/forge` | `shitforge.use` | 打开锻造列表第 1 页（别名 `/dz`、`/duanzao`、`/shitforge`） |
| `/forge open [配方ID]` | `shitforge.use` | 打开主列表或直接进入某个配方 |
| `/forge1` .. `/forgeN` | `shitforge.use` | 按最大页数自动生成的固定页入口（别名 `/dz1` .. `/dzN`） |
| `/forge reload` | `shitforge.admin` | 重新读取配置 |
| `/forge check` | `shitforge.admin` | 检查缺失文件、无效物品 ID 和槽位问题 |
| `/forge debug` | `shitforge.admin` | 识别主手物品对应的配方物品 ID |
| `/forge providers` | `shitforge.admin` | 查看当前 MC 版本与各联动插件状态 |

`shitforge.use` 默认全员可用，`shitforge.admin` 默认 OP 可用。

## 兼容与安全

同一份配置里可以直接混用新旧材质名，例如 `GRAY_STAINED_GLASS_PANE` 和 `STAINED_GLASS_PANE:7`；中文配置文件使用 UTF-8 保存即可。提示文字放在 `plugins/ShitForge/lang/` 下，在 `config.yml` 里修改 `settings.lang` 可以切换 `zh_CN` 或 `en_US`。

点击锻造时会防止同玩家连点重复扣料；如果扣到一半出错，会恢复背包快照并退回已扣货币，记录写入 `plugins/ShitForge/logs/`。重载和日志写入都在后台执行。

## 文档

- [安装与目录说明](docs/README.md)
- [配方与物品写法](docs/recipes.md)
- [界面、语言与配置](docs/gui.md)
- [命令、权限与常见问题](docs/commands.md)

## 构建与许可

需要 JDK 8+ 和 Maven，运行 `mvn clean package`，产物在 `target/ShitForge-1.0.0.jar`。

许可证为 [AGPL-3.0](LICENSE)。
