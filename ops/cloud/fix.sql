-- رفع «أدنى إصدار مدعوم» إلى 58 (أمر المالك 2026-12-23): يظهر لأصحاب النسخ الأقدم تذكيرٌ أقوى بالتحديث، لخفض نسبة الأعطال.
UPDATE app_config SET json=json_set(json, '$.minSupportedVersionCode', 58), updated_at_ms=CAST(strftime('%s','now') AS INTEGER)*1000 WHERE key='android';
