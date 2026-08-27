#!/bin/sh
# Maven Wrapper startup script for UN*X systems
set -e

MAVEN_HOME="${HOME}/.m2/wrapper/dists/apache-maven-3.9.9"
MAVEN_BIN="${MAVEN_HOME}/bin/mvn"

if [ ! -f "${MAVEN_BIN}" ]; then
    echo "Downloading Maven 3.9.9..."
    mkdir -p "${MAVEN_HOME}"
    curl -fsSL "https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.9.9/apache-maven-3.9.9-bin.tar.gz" \
        | tar xz --strip-components=1 -C "${MAVEN_HOME}"
    chmod +x "${MAVEN_BIN}"
fi

exec "${MAVEN_BIN}" "$@"
