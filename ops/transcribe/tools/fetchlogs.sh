#!/bin/bash
# جلب سجلّات مهامّ التفريغ المكتملة إلى logs/
R=$1
gh api "repos/mwqwf/minbar-adkshk/actions/runs/$R/jobs?per_page=100" --jq '.jobs[]|select(.name|startswith("run"))|select(.conclusion=="success")|.id' | while read J; do
  [ -s logs/$R.$J.log ] || gh api repos/mwqwf/minbar-adkshk/actions/jobs/$J/logs 2>/dev/null | sed 's/^[0-9T:.-]*Z //' | grep -E '^(@@T|## )' > logs/$R.$J.log
done
