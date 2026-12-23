#!/usr/bin/env bash
# Kütüphane sunucusu "çok fazla istek" (429) derse bekleyip yeniden dener.
# Gerçek derleme ve test hataları yeniden denenmez, hemen bildirilir.
set -o pipefail
for n in 1 2 3 4 5; do
  ./gradlew --no-daemon "$@" 2>&1 | tee /tmp/gradle.log
  s=$?
  [ $s -eq 0 ] && exit 0
  grep -qE "(status|response) code:? (429|50[0-9])|Read timed out|Connection reset" /tmp/gradle.log || exit $s
  echo "Kütüphane indirilemedi, $((n * 40)) sn sonra yeniden denenecek ($n/5)"
  sleep $((n * 40))
done
exit $s
