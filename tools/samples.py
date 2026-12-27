import json, pathlib, pymupdf, docx, openpyxl
from pathlib import Path
src=json.loads(Path("app/src/main/assets/bank.json").read_text("utf8"))
d=Path("examples")
q=src[0]
(d/"sample.json").write_text(json.dumps([q],ensure_ascii=False,indent=2),"utf8")
text=f"科目：{q['subject']}\n章节：{q['chapter']}\n题型：{q['type']}\n题目：{q['question']}\n答案：{q['answer']}"
(d/"sample.txt").write_text(text,"utf8")
doc=docx.Document()
for line in text.splitlines():doc.add_paragraph(line)
doc.save(d/"sample.docx")
book=openpyxl.Workbook()
book.active.append(list(q))
book.active.append(list(q.values()))
book.save(d/"sample.xlsx")
pdf=pymupdf.open()
page=pdf.new_page()
page.insert_textbox((50,60,540,700),text,fontsize=11,fontname="china-s")
pdf.save(d/"sample.pdf")