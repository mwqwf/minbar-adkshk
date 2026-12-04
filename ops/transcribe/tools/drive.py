import json, glob, sys
sys.path.insert(0,'/tmp/claude-0/w/tools')
import align
SECT = {'L37cjpLX4a7WhaZMYg70':('ابن عاشر','matn/ibn_ashir_A.txt'),'UGKXyBquSLOXERVLh6gM':('الميئية','matn/miyya_A.txt'),
 'YXOHCNAxGVragbN6188p':('الأصول','matn/usul_B.txt'),'vvFdI7pKEx26G6LZhq51':('الأربعين','matn/arbain_A.txt'),
 'PJo44kA6cI2EhAiWmyuG':('الأحاديث','matn/ahadith_user.txt')}
lessons=json.load(open('all_lessons.json'))
logs={}
for p in glob.glob('logs/*.log'): logs.update(align.parse_log(p))
for sub,(name,mp) in SECT.items():
    units,full,starts=align.load_matn(mp)
    ls=[l for l in lessons if l['sub']==sub]
    print('==',name,len(ls),'درسًا؛ مفرَّغ',sum(l['id'] in logs for l in ls),'؛ وحدات المتن',len(units))
    for l in ls:
        d=logs.get(l['id'])
        if not d: print(' ',l['title'],'— لم يُفرَّغ'); continue
        seq,hits=align.align_lesson(d['segs'],full)
        if seq: print(' ',l['title'],l['dur'],'مطابقات',len(seq),'الوحدات',align.unit_of(seq[0]['a'],starts),'→',align.unit_of(seq[-1]['b'],starts))
        else: print(' ',l['title'],l['dur'],'لا مطابقات')
