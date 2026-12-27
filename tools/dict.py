from pathlib import Path
import re,sys,collections
from pypinyin import pinyin,Style,lazy_pinyin
out=Path("app/src/main/assets")
terms=collections.defaultdict(list)
words=[]
for line in (Path(sys.argv[1])/'jieba/dict.txt').read_text('utf8').splitlines():
    w,n,_=line.split()
    if len(w)<=8 and re.fullmatch('[\u3400-\u9fff]+',w):
        words.append((int(n),w))
extra='你好 您好 谢谢 谢谢你 你们 我们 再见 晚安 早上好 中国 中文 输入 输入法 测试 拼音 题库 知题 今天天气很好 今天 天气 怎么样 没问题 什么 为什么 可以 不知道 好的 好吧 学习 传感器 热电偶 电桥 电阻 应变片 灵敏度 迟滞 霍尔 压电式 电涡流 光电效应 线性度 误差 计算机 数据库 静态 动态 采集 电容器 半导体 磁敏 电感 信息技术 苹果手机'.split()
ordered=extra+[w for n,w in sorted(words,reverse=True)[:98000]]
with (out/'han.txt').open('w',encoding='utf8') as f:
    for n in range(0x3400,0xa000):
        c=chr(n)
        readings=pinyin(c,style=Style.NORMAL,heteronym=True,errors='ignore')
        if not readings:continue
        v=readings[0]
        f.write(c+v[0]+'\n')
        for k in v:
            terms[k].append(c)
freq={w:n for n,w in words}
for k,v in terms.items():v.sort(key=lambda w:-freq.get(w,0))
multi=collections.defaultdict(list)
for w in ordered:
    if len(w)>1:
        ks=lazy_pinyin(w)
        for k in (''.join(ks),''.join(t[0] for t in ks)):
            if len(multi[k])<18 and w not in multi[k]:multi[k].append(w)
for k,v in multi.items():
    if k in terms: terms[k][6:6]=v
    else:terms[k]=v
with (out/'words.txt').open('w',encoding='utf8') as f:
    for k,v in sorted(terms.items()):
        f.write(k+' '+' '.join(v)+'\n')
print(len(terms),len(ordered))