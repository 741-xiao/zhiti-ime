"""Regenerate the bundled bank from the user-supplied original."""
import sys, re, json, csv, collections
from pathlib import Path
import pymupdf as pdf
doc=pdf.open(sys.argv[1])
pages=[]
for i,page in enumerate(doc,1):
    body=page.get_text().strip()
    assert body.endswith('\n'+str(i))
    pages.append(body.rsplit('\n',1)[0])
s='\n'.join(pages).split('\n第1 章')[1].split('\n备考提示')[0]
s='第1 章'+s
s=re.sub(r'\n(?=[1-3]\. (?:电磁感应原理|计算应变应力|计算应变片灵敏度|计算电桥输出))',' ',s)
s=s.replace('正\n确】','正确】').replace('错\n误】','错误】')
def clean(t):
    return re.sub(r'\s+',' ',re.sub(r'(?<![a-zA-Z0-9])\n|\n(?![a-zA-Z0-9])','',t)).strip()
data=[]
chapter=kind=''
for part in re.split(r'(?m)(?=^第\d+ 章|^.{2,3}题（\d+ 题）$|^\d+\. )',s):
    if not part:continue
    if part.startswith('第') and '章' in part.splitlines()[0]:
        chapter=part.splitlines()[0].replace(' 章','章').replace('\u3000',' ')
        kind='计算题'
        continue
    if re.match(r'^.{2,3}题（\d+ 题）',part):
        kind=part.split('（')[0]
        continue
    num,part=part.split('. ',1)
    if int(num)!=len(data)+1:
        raise ValueError((num,part[:65],len(data)))
        continue
    qa,_,why=part.partition('解析：')
    qa=re.sub('【(正确|错误)】',r'答案：\1',qa)
    q,_,a=qa.replace('参考答案：','答案：').partition('答案：')
    q,opt= (re.split(r'(?=A[.．])',q,maxsplit=1)+[''])[:2] if kind=='单选题' else (q,'')
    row=dict(number=num,subject='传感器原理与应用',chapter=chapter,type=kind,question=clean(q),options=clean(opt),answer=clean(a),explanation=clean(why))
    if not row['answer'] or not row['question'] or kind=='单选题' and not opt or kind=='判断题' and len(row['answer'])!=2:
        print('review',num,part[:95])
    data.append(row)
print(len(data),collections.Counter(x['type'] for x in data),len(set(x['question'] for x in data)))
assert len(data)==616 and all(x['answer'] and x['question'] for x in data)
Path('app/src/main/assets/bank.json').write_text(json.dumps(data,ensure_ascii=False,indent=1),'utf8')
with open('examples/传感器616题.csv','w',encoding='utf-8-sig',newline='') as f:
    w=csv.DictWriter(f,data[0].keys());w.writeheader();w.writerows(data)