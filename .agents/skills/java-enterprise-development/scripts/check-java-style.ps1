[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string[]]$Path
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$findings = [System.Collections.Generic.List[string]]::new()
$javaFiles = [System.Collections.Generic.List[System.IO.FileInfo]]::new()

function Add-Finding {
    param(
        [Parameter(Mandatory)][string]$Rule,
        [Parameter(Mandatory)][string]$File,
        [Parameter(Mandatory)][int]$Line
    )
    $findings.Add("FINDING=$Rule|$File|line=$Line") | Out-Null
}

foreach ($inputPath in $Path) {
    if (-not (Test-Path -LiteralPath $inputPath)) {
        Write-Output "ERROR=PATH_MISSING|$inputPath"
        exit 2
    }

    $item = Get-Item -LiteralPath $inputPath
    if ($item.PSIsContainer) {
        foreach ($file in (Get-ChildItem -LiteralPath $item.FullName -Recurse -File -Filter '*.java')) {
            $javaFiles.Add($file)
        }
    } elseif ($item.Extension -ieq '.java') {
        $javaFiles.Add($item)
    }
}

$uniqueFiles = @($javaFiles | Sort-Object FullName -Unique)
foreach ($file in $uniqueFiles) {
    $lines = @(Get-Content -LiteralPath $file.FullName -Encoding UTF8)
    $isController = $file.Name -match 'Controller\.java$'
    $isService = $file.Name -match 'Service(?:Impl)?\.java$'

    for ($index = 0; $index -lt $lines.Count; $index++) {
        $line = [string]$lines[$index]
        $lineNumber = $index + 1

        if ($line -match '\bResult\s+(?:(?:final|volatile)\s+)?[A-Za-z_$][A-Za-z0-9_$]*\b') {
            Add-Finding -Rule 'RAW_RESULT' -File $file.FullName -Line $lineNumber
        }
        if ($line -match '\b[A-Z][A-Za-z0-9]*Dto\b|\b[A-Z][A-Za-z0-9]*Vo\b') {
            Add-Finding -Rule 'NONSTANDARD_DTO_VO_SUFFIX' -File $file.FullName -Line $lineNumber
        }
        if ($line -match 'printStackTrace\s*\(') {
            Add-Finding -Rule 'PRINT_STACK_TRACE' -File $file.FullName -Line $lineNumber
        }
        if ($line -match '^\s*import\s+java\.util\.Date\s*;|java\.util\.Date\b') {
            Add-Finding -Rule 'JAVA_UTIL_DATE' -File $file.FullName -Line $lineNumber
        }
        if ($line -match '\bPage(?:DTO|VO|Result)\b|\bCommonPage\b') {
            Add-Finding -Rule 'GENERIC_PAGE_WRAPPER' -File $file.FullName -Line $lineNumber
        }

        if ($isController -and $line -match '@Transactional\b') {
            Add-Finding -Rule 'CONTROLLER_TRANSACTION' -File $file.FullName -Line $lineNumber
        }
        if ($isController -and $line -match '^\s*import\s+.*Mapper\s*;') {
            Add-Finding -Rule 'CONTROLLER_MAPPER_IMPORT' -File $file.FullName -Line $lineNumber
        }
        if ($isController -and $line -match '\bResponseEntity\s*<') {
            Add-Finding -Rule 'CONTROLLER_RESPONSE_ENTITY_CANDIDATE' -File $file.FullName -Line $lineNumber
        }
        if ($isService -and $line -match '\bObject\s+[A-Za-z_$][A-Za-z0-9_$]*\s*\(') {
            Add-Finding -Rule 'SERVICE_OBJECT_RETURN' -File $file.FullName -Line $lineNumber
        }
    }
}

Write-Output "SCANNED_FILES=$($uniqueFiles.Count)"
foreach ($finding in $findings) {
    Write-Output $finding
}

if ($findings.Count -gt 0) {
    Write-Output "STYLE_CHECK_STATUS=FINDINGS"
    exit 1
}

Write-Output 'STATIC_RULES=raw Result;Dto/Vo suffix;Controller transaction;Controller Mapper;Service Object return;printStackTrace;java.util.Date;Controller ResponseEntity;generic page wrapper'
Write-Output 'STYLE_CHECK_STATUS=PASS'
exit 0
