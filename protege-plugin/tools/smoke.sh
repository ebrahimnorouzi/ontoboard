#!/usr/bin/env bash
# Does this jar resolve and start in a real Protege, at the version we think it is? (Linux, macOS)
#
# tools/smoke.ps1 asks it of Protege's Windows downloads; this asks the same of the Linux and macOS
# ones (B1, B2, 1.156.0): the same checks, the same messages, the same verdict lines read from
# ~/.Protege/logs/protege.log. SmokeScriptsAgreeTest holds the two to the same lines.
#
# What it proves
#   - exactly one ontoboard bundle resolved, and Felix started it
#   - the version that started is the version in pom.xml
#   - nothing in our own package threw during startup
#   - no OSGi resolution failure, no classfile-version failure
#
# What it does NOT prove
#   - that anything painted correctly. With --self-test the plugin opens its own tab and builds its
#     views, and this script quotes that line - but nothing here looks at a pixel.
#
# Usage
#   tools/smoke.sh --install ~/Protege-5.6.9 [--self-test] [--heap 2G] [--wait 300] [--version V]
#   xvfb-run -a tools/smoke.sh ...           (a machine without a desktop: Linux CI, WSL)
#
#   --install  Linux: the folder with run.sh, jre/ and plugins/. macOS: Protégé.app.
#   --heap     Linux: put after run.sh's own -Xmx, so it is the one that counts. Without it, the
#              heap is run.sh's own - what somebody starting Protege gets. macOS: written as
#              max_heap_size into the app's conf/jvm.conf, which its launcher reads.
#
# Exit codes
#   0  resolved and started at the expected version, nothing thrown
#   1  a check failed - the failing log lines are printed
#   2  could not run at all (bad install path, no launcher, no log)

set -u

# The verdicts, as smoke.ps1 waits for them: SmokeScriptsAgreeTest holds both to these lines.
check_re='OntoBoard self-check: (PASS|FAIL) ([0-9]+)/([0-9]+)'
test_re='OntoBoard self-test: (PASS|FAIL)'
plugin_re='Plugin: OntoBoard \(([^)]+)\)'

install=''
version=''
heap=''
wait_seconds=120
self_test=0
while [ $# -gt 0 ]; do
  case "$1" in
    --install) install=${2:-}; shift 2 ;;
    --version) version=${2:-}; shift 2 ;;
    --heap) heap=${2:-}; shift 2 ;;
    --wait) wait_seconds=${2:-120}; shift 2 ;;
    --self-test) self_test=1; shift ;;
    *) echo "smoke: unknown option $1" >&2; exit 2 ;;
  esac
done

fail() {
  echo ''
  echo "smoke: $1"
  exit "${2:-2}"
}

# ---------------------------------------------------------------- what we are testing

[ -n "$install" ] || fail 'no --install given'
[ -d "$install" ] || fail "no such install: $install"
install=$(cd "$install" && pwd)

if [ -f "$install/run.sh" ]; then
  kind=linux
  launcher="$install/run.sh"
  plugins="$install/plugins"
elif [ -x "$install/Contents/MacOS/protege" ]; then
  kind=macos
  launcher="$install/Contents/MacOS/protege"
  plugins="$install/Contents/plugins"
else
  fail "no run.sh, and no Contents/MacOS/protege, in $install - is that a Protege install?"
fi

if [ -z "$version" ]; then
  pom="$(cd "$(dirname "$0")/.." && pwd)/pom.xml"
  [ -f "$pom" ] || fail 'no --version given and pom.xml not found'
  version=$(sed -n 's|^  <version>\(.*\)</version>.*|\1|p' "$pom" | head -1)
fi

jars=()
for jar in "$plugins"/ontoboard-*.jar; do
  [ -e "$jar" ] && jars+=("$jar")
done
[ ${#jars[@]} -gt 0 ] || fail "no ontoboard jar in $plugins"
if [ ${#jars[@]} -gt 1 ]; then
  # Bundle-SymbolicName is ontoboard;singleton:=true, so two jars is an unresolved collision rather
  # than an upgrade - and Felix says nothing a user would connect to it.
  fail "two ontoboard jars in plugins - singleton bundle, so neither will resolve: ${jars[*]##*/}" 1
fi

echo "install   $install"
echo "jar       ${jars[0]##*/}  ($(( $(wc -c < "${jars[0]}") / 1048576 )) MB)"
if [ "$self_test" = 1 ]; then
  echo "expecting Plugin: OntoBoard ($version) and OntoBoard self-check: PASS and OntoBoard self-test: PASS"
else
  echo "expecting Plugin: OntoBoard ($version) and OntoBoard self-check: PASS"
fi
# No apostrophe inside a ${...} in double quotes: some bash takes it for an opening quote.
launchers_own="the launcher's own"
heap_said=${heap:+-Xmx$heap}
heap_said=${heap_said:-$launchers_own heap}
echo "heap      $heap_said"

# ---------------------------------------------------------------- the launch line, from run.sh

# Read rather than assumed: 5.6.9's run.sh reads conf/jvm.conf and puts the launcher under
# bundles/, 5.5.0's has -Xmx500M written in and the launcher under bin/. Both put $CMD_OPTIONS on
# their java line before the main class - which is how the options below reach the JVM, and why a
# run.sh without it is refused rather than run without them.
options=''
conf_file=''
conf_was=''
[ "$self_test" = 1 ] && options='-Dontoboard.selftest=true'
if [ "$kind" = linux ]; then
  java_line=$(sed -e ':a' -e '/\\$/N; s/\\\n//; ta' "$launcher" | grep -E 'bin/java' | head -1)
  [ -n "$java_line" ] || fail "could not find the java line in $launcher"
  case "$java_line" in
    *'$CMD_OPTIONS'*) ;;
    *) fail "the java line of $launcher has no \$CMD_OPTIONS, so nothing can be passed to it" ;;
  esac
  [ -n "$heap" ] && options="$options -Xmx$heap"
else
  # The macOS launcher starts Java in its own process and reads conf/jvm.conf - no run.sh, no
  # $CMD_OPTIONS. The JVM reads JAVA_TOOL_OPTIONS whoever starts it; the heap is the launcher's own
  # -Xmx, which comes after it, so it goes into the conf.
  # Whole gigabytes: the launcher writes -Xmx<n>G of what it reads. What the file said is put back
  # once Protege has been ended, so that the install is left as it was found.
  if [ -n "$heap" ]; then
    conf_file="$install/Contents/conf/jvm.conf"
    if [ -f "$conf_file" ]; then
      conf_was=$(cat "$conf_file"; printf x)
    fi
    printf 'max_heap_size=%s\n' "$heap" > "$conf_file"
  fi
fi

# ---------------------------------------------------------------- watch only the new log

log="$HOME/.Protege/logs/protege.log"
offset=0
[ -f "$log" ] && offset=$(wc -c < "$log")

slice() {
  [ -f "$log" ] && tail -c +$((offset + 1)) "$log" 2>/dev/null
}

if [ "$kind" = linux ]; then
  (cd "$install" && CMD_OPTIONS="$options" exec "$launcher") > /dev/null 2>&1 &
else
  (cd "$install/Contents" && JAVA_TOOL_OPTIONS="$options" exec "$launcher") > /dev/null 2>&1 &
fi
started=$!

# run.sh starts java as its child, so the two go together; the macOS launcher is the JVM itself.
end_it() {
  pkill "-$1" -P "$started" 2>/dev/null
  kill "-$1" "$started" 2>/dev/null
}

# Protege installs several plugins; their failures are not ours. Every fatal pattern below is
# therefore matched only on a line that also names our bundle, or in a stack frame of our package.
our_failures() {
  printf '%s\n' "$1" | grep -i 'ontoboard' \
    | grep -E 'failed to install|unresolved constraint|Importing java\.\* packages not allowed'
  printf '%s\n' "$1" | grep -E 'de\.fizkarlsruhe\.ise\.ontoboard.*(Exception|Error)'
}

printf 'waiting   '
text=''
deadline=$(( $(date +%s) + wait_seconds ))
while [ "$(date +%s)" -lt "$deadline" ]; do
  sleep 3
  printf '.'
  text=$(slice)
  # With --self-test there is a second verdict to wait for, and it comes after the first.
  if [ "$self_test" = 1 ]; then
    [[ $text =~ $test_re ]] && break
  else
    [[ $text =~ $check_re ]] && break
  fi
  [ -n "$(our_failures "$text")" ] && break
  kill -0 "$started" 2>/dev/null || break
done
echo ''

# Protege is a desktop application; there is no clean scripted shutdown, so it is ended. That is
# why nothing here asserts on a shutdown marker.
if kill -0 "$started" 2>/dev/null; then
  end_it TERM
  for _ in 1 2 3 4 5; do
    kill -0 "$started" 2>/dev/null || break
    sleep 3
  done
  end_it KILL
fi
if [ -n "$conf_was" ]; then
  printf '%s' "${conf_was%x}" > "$conf_file"
fi
text=$(slice)
[ -n "$text" ] || fail "nothing was written to $log - did Protege start at all?"

# ---------------------------------------------------------------- the checks

problems=()

case "$text" in
  *'Starting bundle ontoboard'*) ;;
  *) problems+=('Felix never started the ontoboard bundle.') ;;
esac

if [[ $text =~ $plugin_re ]]; then
  if [ "${BASH_REMATCH[1]}" != "$version" ]; then
    # The point of the check. Felix keys its cache on symbolic name AND version, so a stale cached
    # bundle can run while a newer jar sits in plugins/.
    problems+=("resolved OntoBoard ${BASH_REMATCH[1]}, expected $version - a stale Felix cache, or the wrong jar")
  fi
else
  problems+=('Protege never logged "Plugin: OntoBoard (...)", so the bundle did not activate.')
fi

if [[ $text =~ $check_re ]]; then
  if [ "${BASH_REMATCH[1]}" != PASS ]; then
    problems+=("self-check ${BASH_REMATCH[2]}/${BASH_REMATCH[3]} checks passed")
    while IFS= read -r line; do
      problems+=("  $line")
    done < <(printf '%s\n' "$text" | grep -E 'OntoBoard self-check FAILED:')
  fi
else
  problems+=('OntoBoard never logged a self-check verdict. The EditorKitHook (OntoBoardStartup) did not run, so nothing confirms ROBOT works inside the bundle.')
fi

if [ "$self_test" = 1 ]; then
  if [[ $text =~ $test_re ]]; then
    if [ "${BASH_REMATCH[1]}" != PASS ]; then
      verdict_line=$(printf '%s\n' "$text" | grep -E 'OntoBoard self-test: FAIL' | head -1)
      problems+=("${verdict_line:+OntoBoard self-test${verdict_line#*OntoBoard self-test}}")
      while IFS= read -r line; do
        problems+=("  $line")
      done < <(printf '%s\n' "$text" | grep -E 'OntoBoard self-test item: .*FAILED')
    fi
  else
    problems+=('--self-test was asked for but OntoBoard never logged a self-test verdict. Either the system property did not reach the JVM, or the self-test did not run.')
  fi
fi

while IFS= read -r line; do
  [ -n "$line" ] && problems+=("$line")
done < <(our_failures "$text")

# These two name no bundle, so they are matched anywhere in the slice.
for pattern in 'UnsupportedClassVersionError' 'zip END header not found'; do
  hit=$(printf '%s\n' "$text" | grep -F "$pattern" | head -1)
  [ -n "$hit" ] && problems+=("$hit")
done
while IFS= read -r line; do
  [ -n "$line" ] && problems+=("out of memory at $heap_said : $line")
done < <(printf '%s\n' "$text" | grep -F 'OutOfMemoryError')

# ---------------------------------------------------------------- the verdict

if [ ${#problems[@]} -gt 0 ]; then
  echo ''
  echo "FAILED  $install  $heap_said"
  for problem in "${problems[@]}"; do
    echo "  - $problem"
  done
  echo ''
  echo "The full slice of this run is in $log past byte $offset."
  exit 1
fi

others=$(printf '%s\n' "$text" | grep -E 'Bundle plugins.*failed to install' | grep -vi 'ontoboard')
if [ -n "$others" ]; then
  echo ''
  echo 'Other plugins in this install failed to load. Not ours, not fixed here, but worth'
  echo 'knowing - a broken neighbour can change what resolves:'
  printf '%s\n' "$others" | sed 's/^/  - /'
fi

echo ''
echo "PASSED  OntoBoard $version resolved and started  ($install, $heap_said)"
# Quoted verbatim so a release receipt can record what the host actually reported.
printf '%s\n' "$text" | grep -E 'OntoBoard self-(check|test)' | sed 's/^.*OntoBoard self-/  OntoBoard self-/'
exit 0
