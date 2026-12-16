#!/usr/bin/env bash
set -euo pipefail
PROJECT_ROOT="$(cd "$(dirname "$0")" && pwd)"
TEST_OUT="$PROJECT_ROOT/build/test-classes"
JSON_JAR="$PROJECT_ROOT/tools/android-json.jar"
mkdir -p "$TEST_OUT"
if [[ ! -f "$JSON_JAR" ]]; then
  echo 'Missing tools/android-json.jar (see README for the pinned test dependency)' >&2
  exit 2
fi
printf '%s  %s\n' 'dfb7bae2f404cfe0b72b4d23944698cb716b7665171812a0a4d0f5926c0fac79' "$JSON_JAR" | sha256sum --check --status
javac -encoding UTF-8 -source 8 -target 8 -classpath "$JSON_JAR" -d "$TEST_OUT" \
  "$PROJECT_ROOT"/app/src/main/java/com/*/binancecopyalert/TradeHistorySupport.java \
  "$PROJECT_ROOT"/app/src/main/java/com/*/binancecopyalert/BinanceTradeTransport.java \
  "$PROJECT_ROOT"/app/src/main/java/com/*/binancecopyalert/MonitorState.java \
  "$PROJECT_ROOT"/app/src/main/java/com/*/binancecopyalert/BinanceProxyConfig.java \
  "$PROJECT_ROOT"/app/src/main/java/com/*/binancecopyalert/BinanceFrontRoute.java \
  "$PROJECT_ROOT"/app/src/main/java/com/*/binancecopyalert/TargetItem.java \
  "$PROJECT_ROOT"/app/src/main/java/com/*/binancecopyalert/PositionBook.java \
  "$PROJECT_ROOT"/app/src/main/java/com/*/binancecopyalert/RoundBook.java \
  "$PROJECT_ROOT"/app/src/main/java/com/*/binancecopyalert/TradeArchive.java \
  "$PROJECT_ROOT"/app/src/main/java/com/*/binancecopyalert/ApiEnvironment.java \
  "$PROJECT_ROOT"/app/src/main/java/com/*/binancecopyalert/FollowLedger.java \
  "$PROJECT_ROOT"/app/src/main/java/com/*/binancecopyalert/FollowStats.java \
  "$PROJECT_ROOT"/app/src/main/java/com/*/binancecopyalert/DelistParse.java \
  "$PROJECT_ROOT"/tools/TradeHistorySelfTest.java \
  "$PROJECT_ROOT"/tools/MonitorStateSelfTest.java \
  "$PROJECT_ROOT"/tools/ProxyConfigSelfTest.java \
  "$PROJECT_ROOT"/tools/ProxyTransportSelfTest.java \
  "$PROJECT_ROOT"/tools/FrontRouteSelfTest.java \
  "$PROJECT_ROOT"/tools/TargetItemSelfTest.java \
  "$PROJECT_ROOT"/tools/PositionBookSelfTest.java \
  "$PROJECT_ROOT"/tools/RoundBookSelfTest.java \
  "$PROJECT_ROOT"/tools/TradeArchiveSelfTest.java \
  "$PROJECT_ROOT"/tools/ApiEnvironmentSelfTest.java \
  "$PROJECT_ROOT"/tools/FollowLedgerSelfTest.java \
  "$PROJECT_ROOT"/tools/FollowStatsSelfTest.java \
  "$PROJECT_ROOT"/tools/DelistParseSelfTest.java
java -cp "$TEST_OUT:$JSON_JAR" com.April.binancecopyalert.TradeHistorySelfTest
java -cp "$TEST_OUT:$JSON_JAR" com.April.binancecopyalert.MonitorStateSelfTest
java -cp "$TEST_OUT:$JSON_JAR" com.April.binancecopyalert.ProxyConfigSelfTest
java -cp "$TEST_OUT:$JSON_JAR" com.April.binancecopyalert.ProxyTransportSelfTest
java -cp "$TEST_OUT:$JSON_JAR" com.April.binancecopyalert.FrontRouteSelfTest
java -cp "$TEST_OUT:$JSON_JAR" com.April.binancecopyalert.TargetItemSelfTest
java -cp "$TEST_OUT:$JSON_JAR" com.April.binancecopyalert.PositionBookSelfTest
java -cp "$TEST_OUT:$JSON_JAR" com.April.binancecopyalert.RoundBookSelfTest
java -cp "$TEST_OUT:$JSON_JAR" com.April.binancecopyalert.TradeArchiveSelfTest
java -cp "$TEST_OUT:$JSON_JAR" com.April.binancecopyalert.ApiEnvironmentSelfTest
java -cp "$TEST_OUT:$JSON_JAR" com.April.binancecopyalert.FollowLedgerSelfTest
java -cp "$TEST_OUT:$JSON_JAR" com.April.binancecopyalert.FollowStatsSelfTest
java -cp "$TEST_OUT:$JSON_JAR" com.April.binancecopyalert.DelistParseSelfTest
