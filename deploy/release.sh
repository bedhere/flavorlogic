#!/bin/bash
# Run as root on the provisioned host. The immutable WAR must already be uploaded.
set -euo pipefail
umask 022
tool=$(cd -- "$(dirname -- "$0")" && pwd)
base=/opt/flavorlogic
public=/var/www/flavorlogic
tag=${1:?release name}
digest=${2:?expected SHA-256}
[[ "$tag" =~ ^[A-Za-z0-9][A-Za-z0-9_-]{0,58}$ && "$digest" =~ ^[a-f0-9]{64}$ ]]
exec 8>/run/lock/flavorlogic-release
flock -n 8 || { echo 'A release is already in progress.' >&2; exit 1; }
war="$base/releases/$tag.war"
echo "$digest  $war" | sha256sum -c -
unzip_check='import zipfile,sys
with zipfile.ZipFile(sys.argv[1]) as z:
    assert z.testzip() is None
    assert "WEB-INF/web.xml" in z.namelist()
    assert not any(p.endswith(("db.properties", ".env")) for p in z.namelist())'
python3 -c "$unzip_check" "$war"
chown root:flapp "$war"
chmod 0640 "$war"
nginx -t
bash "$tool/backup.sh"
if [[ ! -d "$public/$tag" ]]; then
    python3 "$tool/export-public.py" "$war" "$public/$tag.new"
    mv -T "$public/$tag.new" "$public/$tag"
fi
home="$base/tomcat/webapps"
old=$(readlink -f "$home/ROOT.war")
oldpublic=$(readlink -f "$public/live")
test -f "$old"
test -f "$oldpublic/index.html"
switch_war() {
    ln -s "$1" "$home/ROOT.next"
    mv -Tf "$home/ROOT.next" "$home/ROOT.war"
    systemctl restart flavorlogic
    for n in $(seq 1 55); do
        if curl -fsS --max-time 3 -H 'Host: flavorlogic.bedhere.cc' http://127.0.0.1:18086/api/auth/options 2>/dev/null | grep -q '"inviteRequired":true'; then
            return 0
        fi
        sleep 1
    done
    return 1
}
switch_public() {
    ln -s "$1" "$public/live.next"
    mv -Tf "$public/live.next" "$public/live"
}
verify() {
    for path in / /modules/public/guide.html /shared/styles/research.css /api/auth/options; do
        curl --max-time 6 --resolve flavorlogic.bedhere.cc:8443:127.0.0.1 -fsS -o /dev/null "https://flavorlogic.bedhere.cc:8443$path" || return 1
    done
}
if switch_war "$war" && switch_public "$public/$tag" && verify; then
    printf 'Live %s, previous %s and %s\n' "$tag" "$old" "$oldpublic"
    exit 0
fi
echo 'Release check failed. Restoring the previous release.' >&2
switch_public "$oldpublic"
switch_war "$old"
verify
exit 1
