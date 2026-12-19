# 外部题库导入：cn-math-taxonomy

## 来源与授权

数据来自 [xiaoyang111222/cn-math-taxonomy](https://github.com/xiaoyang111222/cn-math-taxonomy)，
使用 v2026.12.11 数据快照。授权为 **CC BY-NC 4.0**：个人学习、教学、研究可免费使用，
商业使用需另行取得授权。完整说明见
[CN_MATH_TAXONOMY_LICENSE.txt](CN_MATH_TAXONOMY_LICENSE.txt)。

## 导入范围

只导入以下七科，且 `grade >= 7`（初中及以上）：

| 学科 | 题数 | 作品（按章聚合） |
| --- | ---: | ---: |
| 语文 | 1,332 | 132 |
| 数学 | 2,512 | 74 |
| 英语 | 2,064 | 101 |
| 物理 | 1,076 | 49 |
| 化学 | 588 | 73 |
| 生物 | 804 | 34 |
| 地理 | 712 | 46 |
| 合计 | **9,088** | **509** |

小学内容、历史/道法/科学/政治/人工智能素养不导入。

## 数据映射

- 每个 `works` 对应一个「学科 + 章」聚合（数学/物理会去掉末尾的
  `1.2.3` 小节号）；`book` 为七年级上册、八年级下册、必修一、选必二等。
- `level_rank`：初中 1，高中 2；`level_name` 对应「初中」「高中」。
- 源题 `type` 映射为：`choice` → 选择题，`numeric` → 填空题，
  `short` → 简答题，`self` → 自评题。
- 源题 `difficulty`：basic 1，standard 2，advanced/challenge 3。
- 源题内嵌 SVG 存入 `questions.figure`；选项 SVG 存入
  `questions.option_figures`（JSONB，按 A-D 对齐）。前端把它转成
  `data:image/svg+xml` 图片，避免直接插入 HTML。
- 三选项选择题补一个「以上都不对」作为 D 项，保证四选项 UI 与判分一致。
- 上游标记 `unordered` 的多值数值题会生成全排列等价答案，顺序不同也能判对；
  有序题仍保持原顺序。
- `external_id` 用于幂等 upsert，重复导入会更新而不是新增。
- `raw_json` 保留上游完整题目，便于后续追溯。

## 生成与导入

```bash
# 1. 准备上游数据目录（含 topics.json 与 questions.json）
python3 scripts/import_taxonomy.py \
  --data /path/to/cn-math-taxonomy-main/data \
  --out /tmp/taxonomy.sql

# 2. 执行迁移（首次）
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f migrations/0009_taxonomy_questions.sql

# 3. 导入（建议在维护窗口执行；单事务）
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f /tmp/taxonomy.sql
```

脚本只生成 SQL，不直接改库；生成的 SQL 带 `BEGIN/COMMIT`，失败会整体回滚。
重复执行第 3 步是安全的（按 `external_id` 更新）。

## 前端适配

- 题目/选项图形由 `web/src/components/game/QuestionFigure.vue` 渲染。
- 练习、面对面 PK、联机房间、题库详情都会显示题干图和选项图。
- `hideChoiceText=true` 的题目只显示选项图形（字母仍保留），避免图形题泄题。
- 新学科通过 `subjects`/`subject_levels` 自动出现在科目选择器、题库筛选、
  练习、房间设置和面对面 PK 中。

## 已知限制

- 上游题目与答案由 AI 生成，未经过教师审核；导入不改变其正确性保证。
- 章节聚合会丢失小节级作品的独立入口，但题目本身仍完整。
- 导入不删除上游已移除的旧题；需要清理时按 `source='cn-math-taxonomy'`
  和目标 `external_id` 集合单独处理。
- 图形为内联 SVG，前端以图片方式渲染；不支持在 SVG 内运行脚本是刻意的安全限制。
