$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$out = Join-Path ([System.IO.Path]::GetTempPath()) ('relay-test-' + [guid]::NewGuid())
New-Item -ItemType Directory $out | Out-Null
try {
    $src = Join-Path $root 'app\src\main\java\org\relay\home'
    & javac --release 17 -d $out (Join-Path $src 'ReminderPlan.java') (Join-Path $src 'StopwatchState.java') (Join-Path $PSScriptRoot 'ReminderPlanTest.java') (Join-Path $src 'CalculatorEngine.java') (Join-Path $PSScriptRoot 'CalculatorEngineTest.java') (Join-Path $src 'HomeLayout.java') (Join-Path $PSScriptRoot 'HomeLayoutTest.java') (Join-Path $src 'OrganiserPlan.java') (Join-Path $PSScriptRoot 'OrganiserPlanTest.java') (Join-Path $src 'PhoneDirectory.java') (Join-Path $PSScriptRoot 'PhoneDirectoryTest.java') (Join-Path $src 'RelayDesign.java') (Join-Path $src 'DomesticLinks.java') (Join-Path $PSScriptRoot 'DesignSystemTest.java') (Join-Path $src 'LocalFind.java') (Join-Path $src 'DayWindow.java') (Join-Path $src 'MessageIndicator.java') (Join-Path $PSScriptRoot 'NativeFoundationTest.java') (Join-Path $src 'EssentialLinks.java') (Join-Path $PSScriptRoot 'EssentialLinksTest.java') (Join-Path $src 'AttentionPolicy.java') (Join-Path $PSScriptRoot 'AttentionPolicyTest.java') (Join-Path $src 'MailCapture.java') (Join-Path $PSScriptRoot 'MailCaptureTest.java') (Join-Path $src 'MessageStore.java') (Join-Path $src 'DirectoryRows.java') (Join-Path $PSScriptRoot 'DirectoryProjectionTest.java') (Join-Path $PSScriptRoot 'MessageStoreTest.java') (Join-Path $PSScriptRoot 'MessageStoreStructureTest.java') (Join-Path $src 'BoundedInput.java') (Join-Path $PSScriptRoot 'BoundedInputTest.java') (Join-Path $src 'ImportStore.java') (Join-Path $src 'OrganiserStore.java') (Join-Path $PSScriptRoot 'OrganiserStoreTest.java') (Join-Path $PSScriptRoot 'ImportStoreTest.java') (Join-Path $src 'NavigationRoute.java') (Join-Path $PSScriptRoot 'NavigationRouteTest.java') (Join-Path $src 'LauncherRefinements.java') (Join-Path $PSScriptRoot 'LauncherRefinementsTest.java') (Join-Path $src 'LauncherPresentation.java') (Join-Path $PSScriptRoot 'LauncherPresentationTest.java') (Join-Path $src 'EverydayProjection.java') (Join-Path $PSScriptRoot 'EverydayProjectionTest.java') (Join-Path $PSScriptRoot 'ParseJava.java')
    if ($LASTEXITCODE) { throw 'Test compilation failed' }
    & java -cp $out org.relay.home.ReminderPlanTest
    if ($LASTEXITCODE) { throw 'Reminder and stopwatch checks failed' }
    & java -cp $out org.relay.home.CalculatorEngineTest
    if ($LASTEXITCODE) { throw 'Calculator checks failed' }
    & java -cp $out org.relay.home.HomeLayoutTest
    if ($LASTEXITCODE) { throw 'Home layout checks failed' }
    & java -cp $out org.relay.home.ImportStoreTest
    if ($LASTEXITCODE) { throw 'Import tests failed' }
    & java -cp $out org.relay.home.OrganiserStoreTest
    if ($LASTEXITCODE) { throw 'Organiser tests failed' }
    & java -cp $out org.relay.home.MessageStoreTest
    if ($LASTEXITCODE) { throw 'Message tests failed' }
    & java -Xmx32m -cp $out org.relay.home.MessageStoreStructureTest
    if ($LASTEXITCODE) { throw 'Message structure checks failed' }
    & java -Xmx32m -cp $out org.relay.home.MessageStoreStructureTest history
    if ($LASTEXITCODE) { throw 'Message history stress checks failed' }
    & java -Xmx32m -cp $out org.relay.home.DirectoryProjectionTest
    if ($LASTEXITCODE) { throw 'Directory projection checks failed' }
    & java -cp $out org.relay.home.BoundedInputTest
    if ($LASTEXITCODE) { throw 'Bounded input checks failed' }
    & java -cp $out org.relay.home.MailCaptureTest
    if ($LASTEXITCODE) { throw 'Mail capture tests failed' }
    & java -cp $out org.relay.home.AttentionPolicyTest
    if ($LASTEXITCODE) { throw 'Attention policy tests failed' }
    & java -cp $out org.relay.home.EssentialLinksTest
    if ($LASTEXITCODE) { throw 'Essential link checks failed' }
    & java -cp $out org.relay.home.NativeFoundationTest
    if ($LASTEXITCODE) { throw 'Native foundation checks failed' }
    & java -cp $out org.relay.home.DesignSystemTest
    if ($LASTEXITCODE) { throw 'Design system checks failed' }
    & java -cp $out org.relay.home.PhoneDirectoryTest
    if ($LASTEXITCODE) { throw 'Phone directory checks failed' }
    & java -cp $out org.relay.home.OrganiserPlanTest
    if ($LASTEXITCODE) { throw 'Organiser plan checks failed' }
    & java -cp $out org.relay.home.NavigationRouteTest
    if ($LASTEXITCODE) { throw 'NavigationRoute checks failed' }
    & java -cp $out org.relay.home.LauncherRefinementsTest
    if ($LASTEXITCODE) { throw 'LauncherRefinements checks failed' }
    & java -cp $out org.relay.home.LauncherPresentationTest
    if ($LASTEXITCODE) { throw 'LauncherPresentation checks failed' }
    & java -cp $out org.relay.home.EverydayProjectionTest
    if ($LASTEXITCODE) { throw 'EverydayProjection checks failed' }
    $files = @(Get-ChildItem $src -Filter '*.java' | ForEach-Object FullName)
    & java -cp $out ParseJava @files
    if ($LASTEXITCODE) { throw 'Syntax checks failed' }
} finally { Remove-Item -Recurse -Force $out }
