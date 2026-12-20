#!/bin/sh
# Memory flags keep the whole platform usable on an 8 GB laptop; override JAVA_OPTS in production.
set -e
name=$(printf %s "$SERVICE" | cut -c1 | tr a-z A-Z)$(printf %s "$SERVICE" | cut -c2-)
exec java ${JAVA_OPTS:--Xmx192m -Xss512k -XX:+UseSerialGC -XX:+UseCompactObjectHeaders -XX:TieredStopAtLevel=1 -XX:MaxMetaspaceSize=192m} \
  -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/urandom -Djava.awt.headless=true \
  -cp "/app/app/$SERVICE.jar:/app/app/common.jar:$(cat /app/app/classpath)" "ma.fiq.$SERVICE.${name}Application"
