#!/usr/bin/env python3
"""Generate idempotent SQL for importing the cn-math-taxonomy question bank.

Only the six supported subjects and grade >= 7 are imported. The generated
SQL uses `external_id` upserts, so rerunning it updates questions instead of
duplicating them.
"""
from __future__ import annotations

import argparse
import hashlib
import itertools
import json
import re
import sys
from collections import Counter, defaultdict
from pathlib import Path

SUBJECTS = {
    "chinese": ("语文", "语"),
    "math": ("数学", "数"),
    "english": ("英语", "En"),
    "physics": ("物理", "物"),
    "chemistry": ("化学", "化"),
    "biology": ("生物", "生"),
    "geography": ("地理", "地"),
}
TYPE_LABELS = {
    "choice": "选择题",
    "numeric": "填空题",
    "short": "简答题",
    "self": "自评题",
}
DIFFICULTY_MAP = {"basic": 1, "standard": 2, "advanced": 3, "challenge": 3}
CN_NUM = {1: "一", 2: "二", 3: "三", 4: "四", 5: "五", 6: "六", 7: "七", 8: "八", 9: "九"}


def sql(value: str | None) -> str:
    if value is None:
        return "NULL"
    return "'" + str(value).replace("'", "''") + "'"


def sha1(value: str) -> str:
    return hashlib.sha1(value.encode("utf-8")).hexdigest()


def subject_of(topic: dict) -> str:
    return topic.get("subject") or "math"


def base_chapter(chapter: str) -> str:
    # 数学/物理的 chapter 常带 1.2.3 小节号；按章聚合，避免产生上千个作品。
    return re.sub(r"\s+\d+(?:\.\d+)*$", "", chapter).strip()


def grade_book(topic: dict) -> str:
    grade = int(topic["grade"])
    semester = topic.get("semester") or "上"
    if grade <= 9:
        if semester == "全":
            return f"{CN_NUM.get(grade, grade)}年级全一册"
        return f"{CN_NUM.get(grade, grade)}年级{'上' if semester == '上' else '下'}册"
    prefix = topic["chapter"].split(" ", 1)[0].strip()
    return prefix or "高中"


def work_id(subject: str, chapter: str) -> str:
    return f"taxonomy:{subject}:{chapter}"


def question_id(source_id: str) -> str:
    return f"taxonomy:q:{source_id}"


def question_rows(topic: dict, question: dict, seq: int, work_external: str) -> dict:
    qtype = question["type"]
    choices = question.get("choices") or []
    options = [""] * 4
    option_figures = [""] * 4
    answer_index = None
    answer_text = str(question.get("answer", ""))

    if qtype == "choice":
        if len(choices) == 3:
            # 现有答题 UI 固定 A-D 四项；补一个中性干扰项，不改变正确答案。
            choices = [*choices, {"key": "D", "text": "以上都不对"}]
        if len(choices) != 4:
            raise ValueError(f"{question.get('id')}: expected 3/4 choices, got {len(choices)}")
        for i, choice in enumerate(choices):
            options[i] = str(choice.get("text", ""))
            option_figures[i] = str(choice.get("figure", ""))
        keys = [str(choice.get("key", "")) for choice in choices]
        if answer_text not in keys:
            raise ValueError(f"{question.get('id')}: answer {answer_text!r} is not a choice key {keys}")
        answer_index = keys.index(answer_text)
        answer_text = options[answer_index]

    accept = [str(item) for item in (question.get("accept") or [])]
    # 上游用全角逗号分隔多值答案。unordered 题补充所有排列，避免顺序不同被判错；
    # 有序题仍只接受原顺序，不擅自放宽。
    if question.get("unordered") and qtype == "numeric" and ("，" in answer_text or "," in answer_text):
        parts = [part.strip() for part in answer_text.replace(",", "，").split("，") if part.strip()]
        if 1 < len(parts) <= 5:
            for perm in itertools.permutations(parts):
                candidate = "，".join(perm)
                if candidate != answer_text and candidate not in accept:
                    accept.append(candidate)
    difficulty = DIFFICULTY_MAP.get(question.get("difficulty"), 2)
    return {
        "external_id": question_id(str(question["id"])),
        "work_external_id": work_external,
        "seq": seq,
        "qtype": TYPE_LABELS.get(qtype, qtype),
        "question": str(question.get("prompt", "")).strip(),
        "options": options,
        "answer_index": answer_index,
        "answer_text": answer_text,
        "answer_accept": "\n".join(str(item) for item in accept),
        "explanation": str(question.get("explanation", "")).strip(),
        "figure": str(question.get("figure", "")),
        "option_figures": option_figures,
        "hide_choice_text": bool(question.get("hideChoiceText", False)),
        "raw_json": json.dumps(question, ensure_ascii=False, separators=(",", ":")),
        "fingerprint": sha1("taxonomy|question|" + str(question["id"])),
        "difficulty": difficulty,
    }


def build(data_dir: Path):
    topics = json.loads((data_dir / "topics.json").read_text())
    questions = json.loads((data_dir / "questions.json").read_text())
    topic_by_id = {str(t["id"]): t for t in topics}

    selected = [t for t in topics if subject_of(t) in SUBJECTS and int(t.get("grade", 0)) >= 7]
    selected_ids = {str(t["id"]) for t in selected}

    groups: dict[str, list[dict]] = defaultdict(list)
    for topic in selected:
        groups[work_id(subject_of(topic), base_chapter(topic["chapter"]))].append(topic)

    work_rows = []
    for external, members in groups.items():
        first = members[0]
        subject = subject_of(first)
        chapter = base_chapter(first["chapter"])
        difficulties = []
        member_ids = {str(t["id"]) for t in members}
        count = 0
        domains = []
        for q in questions:
            if str(q["topicId"]) in member_ids:
                count += 1
                difficulties.append(DIFFICULTY_MAP.get(q.get("difficulty"), 2))
        for t in members:
            domain = str(t.get("domain", "")).strip()
            if domain and domain not in domains:
                domains.append(domain)
        avg = round(sum(difficulties) / len(difficulties)) if difficulties else 2
        work_rows.append({
            "external_id": external,
            "title": chapter,
            "subject": subject,
            "book": grade_book(first),
            "unit": chapter,
            "level_rank": 1 if int(first["grade"]) <= 9 else 2,
            "level_name": "初中" if int(first["grade"]) <= 9 else "高中",
            "description": " · ".join([SUBJECTS[subject][0], *domains[:2], f"{len(members)} 个知识点"]),
            "question_count": count,
            "difficulty": max(1, min(3, avg)),
            "fingerprint": sha1("taxonomy|work|" + external),
        })

    question_rows_out = []
    seq_by_work: Counter[str] = Counter()
    kept_ids = set()
    skipped = Counter()
    for q in questions:
        topic = topic_by_id.get(str(q.get("topicId")))
        if not topic or str(topic["id"]) not in selected_ids:
            continue
        subject = subject_of(topic)
        external = work_id(subject, base_chapter(topic["chapter"]))
        seq_by_work[external] += 1
        row = question_rows(topic, q, seq_by_work[external], external)
        question_rows_out.append(row)
        kept_ids.add(row["external_id"])
        skipped[subject] += 1

    return work_rows, question_rows_out, skipped


def emit_works(rows: list[dict], out) -> None:
    out.write("-- taxonomy works\n")
    for r in rows:
        out.write(
            "INSERT INTO works (title, subject, book, unit, level_rank, level_name, description, "
            "question_count, fingerprint, external_id, difficulty, status, source, updated_at) VALUES ("
            f"{sql(r['title'])}, {sql(r['subject'])}, {sql(r['book'])}, {sql(r['unit'])}, "
            f"{r['level_rank']}, {sql(r['level_name'])}, {sql(r['description'])}, "
            f"{r['question_count']}, {sql(r['fingerprint'])}, {sql(r['external_id'])}, "
            f"{r['difficulty']}, 'published', 'cn-math-taxonomy', now())\n"
            "ON CONFLICT (external_id) WHERE external_id IS NOT NULL DO UPDATE SET "
            "title=EXCLUDED.title, subject=EXCLUDED.subject, book=EXCLUDED.book, unit=EXCLUDED.unit, "
            "level_rank=EXCLUDED.level_rank, level_name=EXCLUDED.level_name, "
            "description=EXCLUDED.description, question_count=EXCLUDED.question_count, "
            "difficulty=EXCLUDED.difficulty, status=EXCLUDED.status, source=EXCLUDED.source, "
            "updated_at=now();\n"
        )


def emit_questions(rows: list[dict], out) -> None:
    out.write("-- taxonomy questions\n")
    for r in rows:
        opts = r["options"]
        figs = json.dumps(r["option_figures"], ensure_ascii=False, separators=(",", ":"))
        ans_index = "NULL" if r["answer_index"] is None else str(r["answer_index"])
        out.write(
            "INSERT INTO questions (work_id, seq, qtype, question, option_a, option_b, option_c, option_d, "
            "answer_index, answer_text, answer_accept, explanation, figure, option_figures, hide_choice_text, "
            "raw_json, fingerprint, external_id, difficulty, status, source, updated_at) "
            "SELECT w.id, "
            f"{r['seq']}, {sql(r['qtype'])}, {sql(r['question'])}, {sql(opts[0])}, {sql(opts[1])}, "
            f"{sql(opts[2])}, {sql(opts[3])}, {ans_index}, {sql(r['answer_text'])}, "
            f"{sql(r['answer_accept'])}, {sql(r['explanation'])}, {sql(r['figure'])}, "
            f"{sql(figs)}::jsonb, {str(r['hide_choice_text']).lower()}, {sql(r['raw_json'])}, "
            f"{sql(r['fingerprint'])}, {sql(r['external_id'])}, {r['difficulty']}, "
            "'published', 'cn-math-taxonomy', now() "
            f"FROM works w WHERE w.external_id = {sql(r['work_external_id'])}\n"
            "ON CONFLICT (external_id) WHERE external_id IS NOT NULL DO UPDATE SET "
            "work_id=EXCLUDED.work_id, seq=EXCLUDED.seq, qtype=EXCLUDED.qtype, "
            "question=EXCLUDED.question, option_a=EXCLUDED.option_a, option_b=EXCLUDED.option_b, "
            "option_c=EXCLUDED.option_c, option_d=EXCLUDED.option_d, "
            "answer_index=EXCLUDED.answer_index, answer_text=EXCLUDED.answer_text, "
            "answer_accept=EXCLUDED.answer_accept, explanation=EXCLUDED.explanation, "
            "figure=EXCLUDED.figure, option_figures=EXCLUDED.option_figures, "
            "hide_choice_text=EXCLUDED.hide_choice_text, raw_json=EXCLUDED.raw_json, "
            "difficulty=EXCLUDED.difficulty, status=EXCLUDED.status, source=EXCLUDED.source, "
            "updated_at=now();\n"
        )


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--data", required=True, help="directory containing topics.json and questions.json")
    parser.add_argument("--out", required=True, help="output .sql path")
    args = parser.parse_args()
    data = Path(args.data)
    works, questions, counts = build(data)
    out_path = Path(args.out)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    with out_path.open("w", encoding="utf-8", newline="\n") as out:
        out.write("\\set ON_ERROR_STOP on\nSET standard_conforming_strings = on;\nBEGIN;\n")
        emit_works(works, out)
        emit_questions(questions, out)
        out.write("UPDATE works SET question_count=(SELECT count(*) FROM questions q WHERE q.work_id=works.id) "
                  "WHERE source='cn-math-taxonomy';\nCOMMIT;\n")
    print(f"works={len(works)} questions={len(questions)} by_subject={dict(counts)}", file=sys.stderr)
    print(out_path, file=sys.stderr)


if __name__ == "__main__":
    main()
