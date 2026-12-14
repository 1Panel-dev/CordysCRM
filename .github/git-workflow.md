# 代码提交与推送规范
## 提交

- 先 `git status` 和 `git diff` 确认改动范围。
- 只 add 本任务相关文件；不要用 `git add -A` 把无关文件带进来。
- **提交前先问用户有没有 TAPD 链接**：有就把链接附在提交信息末尾（空一行后单独一行），没有就正常提交。用户在当前消息里已经给出链接时不用重复问。
- 提交信息统一使用**约定式提交（Conventional Commits）**。如果仓库历史明显在用另一套规范，先跟用户确认，默认仍按本规范。
- 提交描述简洁概括，尽量控制在 100 字符以内（不含 TAPD 链接），不要堆砌文件清单或冗长背景。
- 不要添加 `Co-Authored-By:` 或任何工具/助手署名。
- 实现和单测默认放在同一个提交里；用户要求分开时再分（测试单独提交用 `test: ...`）。
- 如果这次改动还没跑过单测，提交时提醒一句即可，不要为了提交擅自先跑测试。
- 提交后只汇报 commit hash 和分支，**不 push**。

### Commit Message 规范

格式：

```
<type>: <subject>

<空行>
<body>

<空行>
<footer>
```

**type**（必填，取以下之一）：

| type | 含义 |
| --- | --- |
| feat | 新功能 |
| fix | 修补 bug |
| docs | 文档 |
| style | 格式调整（不影响代码运行的变动） |
| refactor | 重构（既不是新增功能，也不是修 bug 的代码变动） |
| perf | 更改代码以提高性能 |
| test | 添加测试 |
| chore | 构建过程或辅助工具的变动 |

**不带 scope**：标题统一写成 `<type>: <subject>`，不要在 type 后加 `(模块名)`。例如用 `fix: 修复表单校验`，不要写 `fix(form): 修复表单校验`。

**subject**（必填）：简要描述本次改动。

- 简洁概括，subject 和必要的 body 合计尽量不超过 100 字符（不含 TAPD 链接）
- 以动词开头，使用第一人称现在时（`change`，而不是 `changed` 或 `changes`）
- 首字母不要大写
- 结尾不用句号 `.`

**body**（选填）：对 subject 的补充描述。

**footer**（选填）：

- 不兼容变更以 `BREAKING CHANGE:` 开头，说明变动、变动理由和迁移方法
- TAPD 链接：有链接时附在消息最末尾——先空一行，再单独一行写链接
- 不要添加 `Co-Authored-By:`、`Generated with ...` 等工具/助手署名或类似信息

示例：

```
feat: add qr code login
```

```
fix: handle empty data
```

```
fix: handle empty data

https://www.tapd.cn/1234567890/bugtrace/bugs/view?bug_id=1123456789001000123
```

提交信息统一用英文， subject 额外遵循首字母小写。

## push

仅在用户明确要求 push 时执行。用户明确说"提交并 push"时先提交再 push；只说"提交"时不要 push。

- 本仓库的常规推送目标为 `origin`（`git@github.com:1Panel-dev/CordysCRM.git`）。用户明确要求 push 后，核对 `git remote get-url --push origin` 与此地址一致，再按下面的分支规则直接推送，无需再次确认。其他远端须由用户指定。
- 当前功能已有对应的远端 `pr@...` 分支时，确认该分支的远端提交是本地提交的祖先，直接用 refspec 快进更新原分支。已有 PR 的后续提交继续走原分支，即使本地相对基分支已有多个提交。只有首次推送这批改动时，才按下文选择 `pr` 或 `repr`。

push 到远端的**分支名必须遵循固定模板**（用于触发 GitHub Actions 的自动建 PR / 自动 rebase）。本地分支保持 `feat/<slug>` / `fix/<slug>` 不变，用 refspec 映射成规范名。

### 远端分支命名规范

模板：

```
pr   → {用途}@{基分支}@{类型}_{作用域1}_{作用域2}
repr → {用途}@{基分支1_基分支2}@{RebaseCommitID}@{类型}_{作用域1}_{作用域2}
```

示例：

```
pr@v2.1@fix_assets_admin_user
repr@v2.0_v2.1_dev@3e5411a@fix_assets_admin_user
```

| 字段 | 说明 |
| --- | --- |
| 用途 | `pr`：Actions 自动创建 PR；`repr`：Actions 自动 rebase 并创建 PR |
| 基分支 | `pr` 填一个基分支（如 `dev`、`master`、`v1.5`、`v2.0`、`v2.1`）；`repr` 可填多个，用 `_` 连接，分别作为操作对象 |
| RebaseCommitID | 仅 `repr` 需要，作为自动 rebase 的起点（**不含**该 commit）；要推最新几次提交就写 `head` / `head2` / `headN`，也可填这批提交前一个提交的 SHA 前 7–8 位 |
| 类型 | 与 Commit Message 的 type 一致：`feat` / `fix` / `docs` / `style` / `refactor` / `perf` / `test` / `chore` |
| 作用域1 | 一级作用域，取任务的一级模块 / 影响范围，如 `assets`（提交信息里不写 scope） |
| 作用域2 | 二级作用域，如 `admin_user` |

规则：

- 字段内部的多个单词用 `-` 连接；`@` 分隔字段；`_` 分隔类型与两个作用域。
- 多个基分支之间用 `_` 连接（如 `v2.0_v2.1_dev`）。
- 远端分支名不能以 `dev`、`master`、`v` 开头。

### 执行步骤

1. **确定用途**：默认 `pr`；用户明确说走自动 rebase 才用 `repr`。另按提交数量区分：
   - 当前分支相对基分支只有一个新提交：用 `pr`。
   - 当前分支相对基分支有多个新提交：用 `repr`，并且**只推送当前分支中最新的一次提交**。典型情况是更早的提交已经各自推送到 `repr` 分支、单独提过 PR，此时不能再把整条分支一起推，否则本次 PR 会混入重复提交。
2. **确定类型和作用域**：type 取本任务提交的类型；作用域1 取任务的一级模块 / 影响范围，作用域2 取任务的二级范围（这两个只用于远端分支名，提交信息里不写 scope）。任一作用域无法确定时问用户，不要编造。
3. **repr 额外确认 RebaseCommitID**：Actions 实际执行 `git rebase <RebaseCommitID> --onto <基分支>`，所以它必须是**要推送的第一条提交的前一个提交**（不含该提交）。只推最新一次提交写 `head`（等价 `HEAD~1`），推最近 N 次写 `headN`，也可填那条分界提交的 SHA 前 7–8 位。写成最新提交本身会让 rebase 范围为 0，`pr@...` 分支等于基分支，不会生成 PR。
4. **生成并校验远端分支名**：

   ```bash
   bash "<skill-base-dir>/scripts/wt.sh" pushname <pr|repr> <基分支> <类型> <作用域1> <作用域2> [RebaseCommitID]
   ```

   脚本会校验字段格式并输出最终分支名。

