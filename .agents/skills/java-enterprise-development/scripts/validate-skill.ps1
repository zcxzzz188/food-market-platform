[CmdletBinding()]
param()

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$skillRoot = Split-Path -Parent $PSScriptRoot
$expectedName = 'java-enterprise-development'
$expectedDirectoryNames = @(
    $expectedName,
    ($expectedName + '-2.0-candidate')
)
$requiredReferences = @(
    'code-style.md',
    'api-controller.md',
    'service-application.md',
    'persistence-mybatis.md',
    'data-model-dto-vo.md',
    'exception-security.md',
    'database-integrity.md',
    'testing-quality.md',
    'migration-refactor.md',
    'project-adoption.md',
    'ai-change-boundaries.md'
)
$requiredScripts = @(
    'validate-skill.ps1',
    'check-java-style.ps1'
)
$errors = [System.Collections.Generic.List[string]]::new()
$utf8Strict = [System.Text.UTF8Encoding]::new($false, $true)

function Add-ValidationError {
    param([Parameter(Mandatory)][string]$Message)
    $errors.Add($Message) | Out-Null
}

function Read-StrictText {
    param([Parameter(Mandatory)][string]$LiteralPath)

    try {
        $bytes = [System.IO.File]::ReadAllBytes($LiteralPath)
        if ($bytes.Length -ge 3 -and $bytes[0] -eq 0xEF -and $bytes[1] -eq 0xBB -and $bytes[2] -eq 0xBF) {
            Add-ValidationError "UTF8_BOM_NOT_ALLOWED=$LiteralPath"
        }

        $text = $utf8Strict.GetString($bytes)
        if ($text.Contains([char]0x0D)) {
            Add-ValidationError "LINE_ENDING_NOT_LF=$LiteralPath"
        }
        if (-not $text.EndsWith([char]0x0A)) {
            Add-ValidationError "FINAL_LF_MISSING=$LiteralPath"
        } elseif ($text.EndsWith(([char]0x0A).ToString() + ([char]0x0A).ToString())) {
            Add-ValidationError "MULTIPLE_FINAL_LF=$LiteralPath"
        }
        return $text
    } catch {
        Add-ValidationError "TEXT_NOT_READABLE=$LiteralPath :: $($_.Exception.Message)"
        return $null
    }
}

function Require-Pattern {
    param(
        [Parameter(Mandatory)][string]$Text,
        [Parameter(Mandatory)][string]$Pattern,
        [Parameter(Mandatory)][string]$RuleName
    )

    if (-not [regex]::IsMatch($Text, $Pattern)) {
        Add-ValidationError "REQUIRED_RULE_MISSING=$RuleName"
    }
}

if (-not (Test-Path -LiteralPath $skillRoot -PathType Container)) {
    Add-ValidationError "SKILL_ROOT_MISSING=$skillRoot"
}

if ((Split-Path -Leaf $skillRoot) -notin $expectedDirectoryNames) {
    Add-ValidationError "SKILL_NAME_DIRECTORY_INVALID=$skillRoot"
}

$textByPath = @{}
$textFiles = @()
if (Test-Path -LiteralPath $skillRoot -PathType Container) {
    $textFiles = @(Get-ChildItem -LiteralPath $skillRoot -Recurse -File |
        Where-Object { $_.Extension -in @('.md', '.yaml', '.yml', '.ps1') } |
        Sort-Object FullName)
    foreach ($file in $textFiles) {
        $textByPath[$file.FullName] = Read-StrictText -LiteralPath $file.FullName
    }
}

$skillMd = Join-Path $skillRoot 'SKILL.md'
if (-not (Test-Path -LiteralPath $skillMd -PathType Leaf)) {
    Add-ValidationError "SKILL_MD_MISSING=$skillMd"
}

$skillText = $null
if ($textByPath.ContainsKey($skillMd)) {
    $skillText = $textByPath[$skillMd]
}
$referenceRoot = Join-Path $skillRoot 'references'
$skillReferenceNames = [System.Collections.Generic.List[string]]::new()

if ($null -ne $skillText) {
    $frontmatterMatch = [regex]::Match($skillText, '\A---\n(?<yaml>[\s\S]*?)\n---\n')
    if (-not $frontmatterMatch.Success) {
        Add-ValidationError 'SKILL_MD_FRONTMATTER_MISSING_OR_INVALID'
    } else {
        $yaml = $frontmatterMatch.Groups['yaml'].Value
        $frontmatterKeys = @([regex]::Matches($yaml, '(?m)^(?<key>[A-Za-z0-9_-]+):') |
            ForEach-Object { $_.Groups['key'].Value })
        if (($frontmatterKeys.Count -ne 2) -or ($frontmatterKeys -notcontains 'name') -or ($frontmatterKeys -notcontains 'description')) {
            Add-ValidationError 'SKILL_MD_FRONTMATTER_KEYS_INVALID'
        }

        $nameMatch = [regex]::Match($yaml, '(?m)^name:\s*(?<value>[^\n]+?)\s*$')
        if (-not $nameMatch.Success -or $nameMatch.Groups['value'].Value -ne $expectedName) {
            $actualName = if ($nameMatch.Success) { $nameMatch.Groups['value'].Value } else { '<missing>' }
            Add-ValidationError "SKILL_NAME_INVALID=$actualName"
        }

        $descriptionMatch = [regex]::Match($yaml, '(?m)^description:\s*(?<value>[^\n]+?)\s*$')
        if (-not $descriptionMatch.Success -or [string]::IsNullOrWhiteSpace($descriptionMatch.Groups['value'].Value)) {
            Add-ValidationError 'SKILL_DESCRIPTION_EMPTY'
        }

        $skillLinks = [regex]::Matches($skillText, '\]\((?<path>[^)#]+(?:\.md|\.ps1))(?:#[^)]*)?\)')
        foreach ($match in $skillLinks) {
            $relativePath = $match.Groups['path'].Value
            $resolvedPath = [System.IO.Path]::GetFullPath((Join-Path $skillRoot $relativePath))
            $rootPrefix = [System.IO.Path]::GetFullPath($skillRoot).TrimEnd('\') + '\'
            if (-not $resolvedPath.StartsWith($rootPrefix, [System.StringComparison]::OrdinalIgnoreCase)) {
                Add-ValidationError "SKILL_LINK_OUTSIDE_ROOT=$relativePath"
            } elseif (-not (Test-Path -LiteralPath $resolvedPath -PathType Leaf)) {
                Add-ValidationError "SKILL_LINK_MISSING=$relativePath"
            }
        }

        foreach ($match in [regex]::Matches($skillText, '(?i)references/(?<name>[A-Za-z0-9][A-Za-z0-9._-]*\.md)')) {
            $referenceName = $match.Groups['name'].Value
            if (-not $skillReferenceNames.Contains($referenceName)) {
                $skillReferenceNames.Add($referenceName) | Out-Null
            }
        }

        $routeMatch = [regex]::Match($skillText, '(?is)## Reference 路由(?<body>.*?)(?:\n## |\z)')
        if ($routeMatch.Success) {
            foreach ($match in [regex]::Matches($routeMatch.Groups['body'].Value, '(?<name>[A-Za-z0-9][A-Za-z0-9._-]*\.md)')) {
                $referenceName = $match.Groups['name'].Value
                if (-not $skillReferenceNames.Contains($referenceName)) {
                    $skillReferenceNames.Add($referenceName) | Out-Null
                }
            }
        }

        foreach ($referenceName in $skillReferenceNames) {
            $referencePath = Join-Path $referenceRoot $referenceName
            if (-not (Test-Path -LiteralPath $referencePath -PathType Leaf)) {
                Add-ValidationError "SKILL_REFERENCE_MISSING=$referenceName"
            }
        }
    }
}

foreach ($referenceName in $requiredReferences) {
    $referencePath = Join-Path $referenceRoot $referenceName
    if (-not (Test-Path -LiteralPath $referencePath -PathType Leaf)) {
        Add-ValidationError "REFERENCE_MISSING=$referenceName"
    }
}

$scriptsRoot = Join-Path $skillRoot 'scripts'
foreach ($scriptName in $requiredScripts) {
    $scriptPath = Join-Path $scriptsRoot $scriptName
    if (-not (Test-Path -LiteralPath $scriptPath -PathType Leaf)) {
        Add-ValidationError "SCRIPT_MISSING=$scriptName"
    }
}

$openAiPath = Join-Path (Join-Path $skillRoot 'agents') 'openai.yaml'
if (-not (Test-Path -LiteralPath $openAiPath -PathType Leaf)) {
    Add-ValidationError "OPENAI_YAML_MISSING=$openAiPath"
} elseif ($textByPath.ContainsKey($openAiPath)) {
    $openAiText = $textByPath[$openAiPath]
    $topKeys = @([regex]::Matches($openAiText, '(?m)^(?<key>[A-Za-z0-9_-]+):') |
        ForEach-Object { $_.Groups['key'].Value })
    if (($topKeys.Count -ne 1) -or ($topKeys[0] -ne 'interface')) {
        Add-ValidationError 'OPENAI_YAML_TOP_LEVEL_INVALID'
    }

    $interfaceFields = @([regex]::Matches($openAiText, '(?m)^  (?<key>[A-Za-z0-9_-]+):') |
        ForEach-Object { $_.Groups['key'].Value })
    $allowedFields = @('display_name', 'short_description', 'default_prompt')
    if (($interfaceFields.Count -ne 3) -or
        (@($interfaceFields | Where-Object { $_ -notin $allowedFields }).Count -gt 0) -or
        (@($allowedFields | Where-Object { $_ -notin $interfaceFields }).Count -gt 0)) {
        Add-ValidationError 'OPENAI_YAML_INTERFACE_FIELDS_INVALID'
    }

    $fieldValues = @{}
    foreach ($fieldMatch in [regex]::Matches($openAiText, '(?m)^  (?<key>[A-Za-z0-9_-]+):\s+"(?<value>.*)"\s*$')) {
        $fieldValues[$fieldMatch.Groups['key'].Value] = $fieldMatch.Groups['value'].Value
    }
    foreach ($requiredField in $allowedFields) {
        if (-not $fieldValues.ContainsKey($requiredField)) {
            Add-ValidationError "OPENAI_YAML_QUOTED_FIELD_MISSING=$requiredField"
        }
    }
    if ($fieldValues.ContainsKey('short_description')) {
        $shortLength = $fieldValues['short_description'].Length
        if ($shortLength -lt 25 -or $shortLength -gt 64) {
            Add-ValidationError "OPENAI_YAML_SHORT_DESCRIPTION_LENGTH=$shortLength"
        }
    }
    if ($fieldValues.ContainsKey('default_prompt') -and
        -not $fieldValues['default_prompt'].Contains('$java-enterprise-development')) {
        Add-ValidationError 'OPENAI_YAML_DEFAULT_PROMPT_SKILL_REFERENCE_MISSING'
    }
}

$allTextBuilder = [System.Text.StringBuilder]::new()
foreach ($file in $textFiles) {
    if ($null -ne $textByPath[$file.FullName]) {
        [void]$allTextBuilder.AppendLine($textByPath[$file.FullName])
    }
}
$allText = $allTextBuilder.ToString()

Require-Pattern -Text $allText -Pattern 'IMPLEMENT' -RuleName 'MODE_IMPLEMENT'
Require-Pattern -Text $allText -Pattern 'REFACTOR' -RuleName 'MODE_REFACTOR'
Require-Pattern -Text $allText -Pattern 'REVIEW' -RuleName 'MODE_REVIEW'
Require-Pattern -Text $allText -Pattern 'PageHelper' -RuleName 'PAGEHELPER_CONDITIONAL_DEFAULT'
Require-Pattern -Text $allText -Pattern 'Result<T>' -RuleName 'GENERIC_RESULT'
Require-Pattern -Text $allText -Pattern '@Resource' -RuleName 'RESOURCE_DEFAULT'
Require-Pattern -Text $allText -Pattern '@Data' -RuleName 'LOMBOK_DATA_STYLE'
Require-Pattern -Text $allText -Pattern 'BusinessException' -RuleName 'BUSINESS_EXCEPTION'
Require-Pattern -Text $allText -Pattern 'GlobalExceptionHandler' -RuleName 'GLOBAL_EXCEPTION_HANDLER'
Require-Pattern -Text $allText -Pattern 'OWNED_DEFECT' -RuleName 'REVIEW_OWNED_DEFECT'
Require-Pattern -Text $allText -Pattern 'UPSTREAM_BLOCKER' -RuleName 'REVIEW_UPSTREAM_BLOCKER'
Require-Pattern -Text $allText -Pattern 'NOT_VERIFIED' -RuleName 'NOT_VERIFIED_BOUNDARY'

$forbiddenTerms = @(
    (-join @([char]0x6D59, [char]0x6C5F)),
    (-join @([char]0x98DF, [char]0x54C1, [char]0x5E02, [char]0x96C6)),
    ('Org' + 'anizer'),
    ('Mar' + 'ket'),
    ('Sli' + 'ce 0'),
    ('Sli' + 'ce 1'),
    ('chen' + '-stack')
)
foreach ($forbiddenTerm in $forbiddenTerms) {
    if ($allText.IndexOf($forbiddenTerm, [System.StringComparison]::OrdinalIgnoreCase) -ge 0) {
        Add-ValidationError "PROJECT_BUSINESS_FACT_FOUND=$forbiddenTerm"
    }
}

$documentationTextBuilder = [System.Text.StringBuilder]::new()
foreach ($file in ($textFiles | Where-Object { $_.Extension -in @('.md', '.yaml', '.yml') })) {
    if ($null -ne $textByPath[$file.FullName]) {
        [void]$documentationTextBuilder.AppendLine($textByPath[$file.FullName])
    }
}
$documentationText = $documentationTextBuilder.ToString()
$temporaryMetadataPatterns = @(
    'JAVA_ENTERPRISE_DEVELOPMENT_2_0_CANDIDATE',
    '2\.0-candidate',
    '候选包'
)
foreach ($temporaryMetadataPattern in $temporaryMetadataPatterns) {
    if ([regex]::IsMatch($documentationText, $temporaryMetadataPattern, [System.Text.RegularExpressions.RegexOptions]::IgnoreCase)) {
        Add-ValidationError "TEMPORARY_CANDIDATE_METADATA_FOUND=$temporaryMetadataPattern"
    }
}

$forbiddenSkillDirectories = @('java-code-style', 'java-code-review', 'java-code-refactor')
foreach ($forbiddenDirectory in $forbiddenSkillDirectories) {
    if (Test-Path -LiteralPath (Join-Path (Split-Path -Parent $skillRoot) $forbiddenDirectory) -PathType Container) {
        Add-ValidationError "UNIFIED_SKILL_DIRECTORY_VIOLATION=$forbiddenDirectory"
    }
}

$scriptFiles = @($textFiles | Where-Object { $_.Extension -eq '.ps1' })
foreach ($scriptFile in $scriptFiles) {
    $tokens = $null
    $parseErrors = $null
    [System.Management.Automation.Language.Parser]::ParseFile(
        $scriptFile.FullName,
        [ref]$tokens,
        [ref]$parseErrors
    ) | Out-Null
    if ($null -ne $parseErrors -and $parseErrors.Count -gt 0) {
        Add-ValidationError "POWERSHELL_SYNTAX_INVALID=$($scriptFile.FullName)"
    }
}

Write-Output "SKILL_ROOT=$skillRoot"
Write-Output "SKILL_NAME=$expectedName"
Write-Output "TEXT_FILE_COUNT=$($textFiles.Count)"
foreach ($file in (Get-ChildItem -LiteralPath $skillRoot -Recurse -File | Sort-Object FullName)) {
    $hash = (Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash
    $rootPrefix = [System.IO.Path]::GetFullPath($skillRoot).TrimEnd('\') + '\'
    $relativePath = [System.IO.Path]::GetFullPath($file.FullName).Substring($rootPrefix.Length).Replace('\', '/')
    Write-Output "FILE_SHA256=$hash $relativePath"
}

if ($errors.Count -gt 0) {
    foreach ($validationError in $errors) {
        Write-Output "ERROR=$validationError"
    }
    Write-Output 'VALIDATION_STATUS=FAIL'
    exit 1
}

Write-Output 'SKILL_MD_FRONTMATTER=PASS'
Write-Output 'OPENAI_YAML_STRUCTURE=PASS'
Write-Output 'REQUIRED_REFERENCES=PASS'
Write-Output 'REQUIRED_SCRIPTS=PASS'
Write-Output 'RELATIVE_LINKS=PASS'
Write-Output "REFERENCES_COUNT=$(@(Get-ChildItem -LiteralPath $referenceRoot -File -Filter '*.md').Count)"
Write-Output 'SKILL_DEAD_REFERENCE=NONE'
Write-Output 'TEXT_ENCODING=PASS'
Write-Output 'POWERSHELL_SYNTAX=PASS'
Write-Output 'PROJECT_FACT_SCAN=PASS'
Write-Output 'PROJECT_BUSINESS_FACTS=NONE'
Write-Output 'TEMPORARY_CANDIDATE_METADATA=NONE'
Write-Output 'VALIDATION_STATUS=PASS'
exit 0
