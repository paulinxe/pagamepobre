#!/bin/sh
set -eu
# Maven image defaults MAVEN_CONFIG to /root/.m2; dev runs as `app`, so we must use
# /home/app/.m2 (see Dockerfile ENV). Named volumes often mount root-owned; fix once
# per start while we are still root, then delegate to the stock Maven entrypoint.
#
# Maven output lives under /var/maven-target (named volume), not ./api/target under
# the bind mount, so UID mismatches on the host tree cannot block creating classes/.
if [ "$(id -u)" = 0 ]; then
	mkdir -p /home/app/.m2 /var/maven-target /var/log/pagamepobre
	chown -R app:app /home/app/.m2
	chown -R app:app /var/maven-target
	chmod -R u+rwX /var/maven-target
	chown -R app:app /var/log/pagamepobre
	exec runuser -u app -g app -- /usr/local/bin/mvn-entrypoint.sh "$@"
fi
exec /usr/local/bin/mvn-entrypoint.sh "$@"
