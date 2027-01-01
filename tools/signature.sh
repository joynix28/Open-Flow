#!/usr/bin/env bash
# Passe une clé de signature d'un dépôt à l'autre sans jamais la montrer : elle est chiffrée pour le certificat public
# d'Open Flow, et seule la clé privée gardée dans les secrets du dépôt peut la rouvrir.
#   signature.sh seal <certificat.pem> <clé.jks> <sortie.cms>
#   signature.sh open <entrée.cms> <clé.jks>     (avec JOYNIXSCRIBE_STORE_FILE, _STORE_PASSWORD, _KEY_ALIAS, _KEY_PASSWORD)
set -euo pipefail
case "$1" in
  seal) openssl cms -encrypt -binary -aes-256-gcm -in "$3" -outform PEM -out "$4" -recip "$2" -keyopt rsa_padding_mode:oaep -keyopt rsa_oaep_md:sha256 ;;
  open)
    dir="$(mktemp -d)"; trap 'rm -rf "$dir"' EXIT; umask 077
    export P="$JOYNIXSCRIBE_STORE_PASSWORD" K="$JOYNIXSCRIBE_KEY_PASSWORD" T="$(openssl rand -hex 16)"
    keytool -importkeystore -srckeystore "$JOYNIXSCRIBE_STORE_FILE" -srcstorepass:env P -srcalias "$JOYNIXSCRIBE_KEY_ALIAS" -srckeypass:env K -destkeystore "$dir/a.p12" -deststoretype PKCS12 -deststorepass:env T -destkeypass:env T 2> /dev/null
    openssl pkcs12 -in "$dir/a.p12" -passin env:T -nodes -nocerts -out "$dir/key.pem" 2> /dev/null
    openssl pkcs12 -in "$dir/a.p12" -passin env:T -nokeys -out "$dir/cert.pem" 2> /dev/null
    openssl cms -decrypt -binary -inform PEM -in "$2" -recip "$dir/cert.pem" -inkey "$dir/key.pem" -out "$3" ;;
esac
