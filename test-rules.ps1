param([string]$JavaPath='')
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'scripts/environment.ps1')
$JavaPath=Resolve-ProjectJava $JavaPath
$testDirectory=Join-Path $PSScriptRoot 'build-offline/tests'
New-Item -ItemType Directory -Path $testDirectory -Force | Out-Null
$sources=@(
 (Join-Path $PSScriptRoot 'app/src/main/java/cn/nearby/todo/demo/RuleEngine.java'),
 (Join-Path $PSScriptRoot 'app/src/main/java/cn/nearby/todo/demo/CandidatePolicy.java'),
 (Join-Path $PSScriptRoot 'app/src/main/java/cn/nearby/todo/demo/TaskDistance.java'),
 (Join-Path $PSScriptRoot 'app/src/main/java/cn/nearby/todo/demo/PlaceRanking.java'),
 (Join-Path $PSScriptRoot 'tests/SearchCases.java'),
 (Join-Path $PSScriptRoot 'tests/PlaceRankingTest.java'),
 (Join-Path $PSScriptRoot 'tests/RuleEngineTest.java'),
 (Join-Path $PSScriptRoot 'tests/MvpRulesTest.java'),
 (Join-Path $PSScriptRoot 'tests/TaskDistanceTest.java'),
 (Join-Path $PSScriptRoot 'tests/CustomRadiusTest.java')
)
& (Get-ProjectJavaTool $JavaPath 'javac') -encoding UTF-8 -d $testDirectory @sources
if($LASTEXITCODE -ne 0){throw 'Rule compilation failed'}
foreach($testClass in @('cn.nearby.todo.demo.RuleEngineTest','cn.nearby.todo.demo.MvpRulesTest','cn.nearby.todo.demo.TaskDistanceTest','cn.nearby.todo.demo.CustomRadiusTest','cn.nearby.todo.demo.PlaceRankingTest','cn.nearby.todo.demo.SearchCases')){
 & (Get-ProjectJavaTool $JavaPath 'java') -cp $testDirectory $testClass
 if($LASTEXITCODE -ne 0){throw "Failed: $testClass"}
}
