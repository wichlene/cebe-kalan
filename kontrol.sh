#!/bin/bash
# Sayfa bozuksa yayın durur, telefonlara gitmez.
D=$(google-chrome --headless=new --no-sandbox --disable-gpu --virtual-time-budget=3000 --dump-dom "file://$PWD/web/index.html" 2>/dev/null)
if grep -Eq 'id="net">[−-]?[0-9.]+<small>TL' <<<"$D"; then echo "Sayfa sağlam"; else echo "Sayfa açılmıyor ya da hesap yapmıyor"; exit 1; fi
