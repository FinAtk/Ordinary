#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
src=app/src/main/java/org/relay/home
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
javac --release 17 -d "$out" "$src"/{OrganiserPlan,PhoneDirectory,RelayDesign,DomesticLinks,LocalFind,DayWindow,MessageIndicator,EssentialLinks,AttentionPolicy,MailCapture,MessageStore,DirectoryRows,BoundedInput,ImportStore,ImportBudget,OrganiserStore,HomeLayout,NavigationRoute,CalculatorEngine,ReminderPlan,StopwatchState}.java tests/*.java
for name in ReminderPlan CalculatorEngine HomeLayout NavigationRoute OrganiserPlan PhoneDirectory DesignSystem NativeFoundation EssentialLinks ImportStore OrganiserStore MessageStore BoundedInput MailCapture AttentionPolicy; do java -cp "$out" "org.relay.home.${name}Test"; done
java -Xmx32m -cp "$out" org.relay.home.MessageStoreStructureTest
java -Xmx32m -cp "$out" org.relay.home.MessageStoreStructureTest history
java -Xmx32m -cp "$out" org.relay.home.DirectoryProjectionTest
java -Xmx32m -cp "$out" org.relay.home.ImportBoundsTest
java -Xmx32m -cp "$out" org.relay.home.ImportPolicyTest
java -cp "$out" ParseJava "$src"/*.java
