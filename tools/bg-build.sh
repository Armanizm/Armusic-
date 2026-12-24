#!/bin/bash
# Usage: tools/bg-build.sh <gradle tasks...>  -> runs detached, log in /tmp/abuild.log (ends with EXIT=<code>)
. /workspace/tools/env.sh
cd "$(dirname "$0")/.."
./gradlew "$@" --console=plain > /tmp/abuild.log 2>&1
echo "EXIT=$?" >> /tmp/abuild.log
