#!/usr/bin/env bash
#
# Tests the quickstart command the way a user runs it: sets up the client of a new application with it, builds the
# client and the application, and checks that the example page is rendered on the server and can save a task.
#
# Requires Java 21, Node.js 22 or later, and access to Maven Central and the npm registry.
# Usage: quickstart-test/run.sh [port]

set -euo pipefail

port=${1:-18090}
root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
work=$root/build/quickstart-test
app=$work/app
page=http://localhost:$port/welcome

property() {
    sed -n "s/^$1=//p" "$root/gradle.properties"
}

step() {
    printf '\n==> %s\n' "$1"
}

fail() {
    echo "FAILED: $1" >&2
    if [ -f "$work/app.log" ]; then
        tail -n 60 "$work/app.log" >&2
    fi
    exit 1
}

app_gradle() {
    "$root/gradlew" -p "$app" --console=plain \
        -PgrailsVersion="$(property grailsVersion)" \
        -PpluginVersion="$(property projectVersion)" \
        -PpluginRepository="$work/repository" \
        "$@"
}

rm -rf "$work"
mkdir -p "$work/run"
cp -R "$root/quickstart-test/app" "$app"

step 'Publishing the plugin to a local repository'
"$root/gradlew" -p "$root" --console=plain --no-configuration-cache -Dmaven.repo.local="$work/repository" publishToMavenLocal

step 'Running the quickstart command'
app_gradle inertiaQuickstart

step 'Building the client'
(cd "$app" && npm install --no-fund --no-audit && npm run build)

step 'Building the application'
app_gradle bootWar

step 'Starting the application'
if curl -s -o /dev/null "http://localhost:$port"; then
    fail "port $port is in use, give another one as the argument"
fi
# Started from an empty directory, since Grails otherwise reads the views from grails-app instead of from the war
(
    cd "$work/run"
    SERVER_PORT=$port INERTIA_SSR_ENABLED=true INERTIA_SSR_BUNDLE=$app/src/main/resources/ssr/ssr.js \
        exec java -jar "$app"/build/libs/quickstart-test-0.1.war > "$work/app.log" 2>&1
) &
pid=$!
trap 'kill $pid 2> /dev/null || true; wait $pid 2> /dev/null || true' EXIT

for _ in $(seq 60); do
    kill -0 $pid 2> /dev/null || fail 'the application stopped'
    if curl -s -o /dev/null "$page"; then
        break
    fi
    sleep 1
done

step 'Checking the example page'
html=$(curl -sS --fail "$page") || fail 'the page is not found'
grep -q 'data-server-rendered="true"' <<< "$html" || fail 'the page is not rendered on the server'
grep -q '<h1[^>]*>quickstart-test is running</h1>' <<< "$html" || fail 'the heading of the page is missing'

assets=$(grep -oE '/static/dist/[^"]+\.(js|css)' <<< "$html" | sort -u)
for type in js css; do
    grep -q "\.$type\$" <<< "$assets" || fail "the page has no $type file"
done
for asset in $assets; do
    curl -sS --fail -o /dev/null "http://localhost:$port$asset" || fail "$asset is not found"
done

cookies=$work/cookies
curl -sS --fail -c "$cookies" -b "$cookies" -o /dev/null \
    -H 'X-Inertia: true' -H 'Content-Type: application/json' -d '{"title": "Added by the test"}' "$page/save" ||
    fail 'the task is not saved'
html=$(curl -sS --fail -b "$cookies" "$page") || fail 'the page is not found after saving'
grep -q '>Added by the test<' <<< "$html" || fail 'the saved task is not on the page'

step 'The quickstart command works'
