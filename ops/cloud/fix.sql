-- 2026-12-24 (أمر المالك: «نعم، صحّح الدرس 24»): تصحيح نصّ درس ابن دريد ٢٤ بالكتابة فوقه.
-- النصّ السابق يُحفظ في extra_json ($.textBefore20261224) قبل الكتابة، والتحديث مشروطٌ بأن يكون النصّ القائم هو المعيب (فيه «من ملك» ملحقاً، وليس فيه بيت «الحرص»).
-- الأبيات كما شرحها الشيخ في التسجيل: «فيما أفاد» (سُمعت مرّتين)، وبيت «من ملّك الحرص القياد» (سُمع)، و«رنت» من نشرة ميزان العرب.
UPDATE transcripts SET extra_json=json_set(coalesce(extra_json,'{}'),'$.textBefore20261224',text), text='وهم لمن أملق أعداء وإن — شاركهم فيما أفاد وحوى
عاجمت أيامي وما الغر كمن — تأزر الدهر عليه وارتدى
لا ينفع اللب بلا جد ولا — يحطك الجهل إذا الجد علا
من لم تفده عبرا أيامه — كان العمى أولى به من الهدى
من لم يعظه الدهر لم ينفعه ما — راح به الواعظ يوما أو غدا
من قاس ما لم يره بما يرى — أراه ما يدنو إليه ما نأى
من ملك الحرص القياد لم يزل — يكرع في ماء من الذل صرى
من عارض الأطماع باليأس رنت — إليه عين العز من حيث رنا
من عطف النفس على مكروهها — كان الغنى قرينه حيث انتوى
من لم يقف عند انتهاء قدره — تقاصرت عنه فسيحات الخطا
من ضيع الحزم جنى لنفسه — ندامة ألذع من سفع الذكا', updated_at_ms=CAST(strftime('%s','now') AS INTEGER)*1000 WHERE lesson_id='up_1793852285456_7_1650' AND instr(text,'من ملك')>0 AND instr(text,'الحرص')=0;
-- ترتيب ابن دريد: «(30)» تسجيلٌ مطابق للدرس ٢٨ حرفاً حرفاً في الصوت المفكوك (مقارنة PCM)، و«مجهول الترتيب (1)» يبدأ بالبيت التالي مباشرةً لآخر بيت في الدرس ٢٩ ويقع قبل الدرس ٣١،
-- فهو الدرس ٣٠، و«مجهول الترتيب (2)» تسجيلٌ مطابق للدرس ١٨. القيم السابقة (العنوان وترتيب الإنشاء) تُحفظ في extra_json ($.before20261224). المعرّفات لا تتغيّر، فالتقدّم والتنزيلات باقية.
UPDATE lessons SET extra_json=json_set(coalesce(extra_json,'{}'),'$.before20261224',json_object('title',title,'created_at_ms',created_at_ms)), title='الدرسُ (30)', created_at_ms=1793852465792, updated_at_ms=CAST(strftime('%s','now') AS INTEGER)*1000 WHERE id='up_1793853045616_22_7987' AND title='ابن دريد ابن دريد مجهول الترتيب (1)';
UPDATE lessons SET extra_json=json_set(coalesce(extra_json,'{}'),'$.before20261224',json_object('title',title,'created_at_ms',created_at_ms)), title='الدرسُ (28) — تسجيل مكرّر', created_at_ms=1793852411246, updated_at_ms=CAST(strftime('%s','now') AS INTEGER)*1000 WHERE id='up_1793852465775_13_2969' AND title='(30)';
UPDATE lessons SET extra_json=json_set(coalesce(extra_json,'{}'),'$.before20261224',json_object('title',title,'created_at_ms',created_at_ms)), title='الدرسُ (18) — تسجيل مكرّر', created_at_ms=1793852103541, updated_at_ms=CAST(strftime('%s','now') AS INTEGER)*1000 WHERE id='up_1793853109347_23_9511' AND title='ابن دريد مجهول الترتيب (2)';
