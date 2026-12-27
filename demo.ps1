$ErrorActionPreference = "Stop"
$Gateway = "http://localhost:8082"

Write-Host "=== FinCore 3-Minute End-to-End Interview Demo (via Secured API Gateway :8082) ===" -ForegroundColor Cyan

function Get-Token($userId, $role) {
    $res = Invoke-RestMethod -Method Post -Uri "$Gateway/api/v1/auth/token" `
        -ContentType "application/json" `
        -Body (@{ userId = $userId; role = $role } | ConvertTo-Json)
    return $res.accessToken
}

$custToken = Get-Token "demo-customer" "CUSTOMER"
$officerToken = Get-Token "demo-officer" "COMPLIANCE_OFFICER"
$adminToken = Get-Token "demo-admin" "ADMIN"
Write-Host "1. Issued JWTs for CUSTOMER, COMPLIANCE_OFFICER, and ADMIN." -ForegroundColor Green

$email = "alice." + [Guid]::NewGuid().ToString().Substring(0, 6) + "@fincore.demo"
$customer = Invoke-RestMethod -Method Post -Uri "$Gateway/api/v1/customers" `
    -Headers @{ Authorization = "Bearer $custToken" } `
    -ContentType "application/json" `
    -Body (@{ fullName = "Alice Demo"; email = $email; panNumber = "ABCDE1234F" } | ConvertTo-Json)
Write-Host "2. Onboarded Customer (PAN masked=$($customer.panMasked), KYC=$($customer.kycStatus))." -ForegroundColor Green

$verified = Invoke-RestMethod -Method Post -Uri "$Gateway/api/v1/customers/$($customer.id)/kyc/decision" `
    -Headers @{ Authorization = "Bearer $officerToken" } `
    -ContentType "application/json" `
    -Body (@{ decision = "VERIFIED"; remarks = "Video KYC verified" } | ConvertTo-Json)
Write-Host "3. Compliance Officer approved KYC -> $($verified.kycStatus)." -ForegroundColor Green

$aliceWallet = Invoke-RestMethod -Method Post -Uri "$Gateway/api/v1/accounts" `
    -Headers @{ Authorization = "Bearer $custToken" } `
    -ContentType "application/json" `
    -Body (@{ ownerName = "Alice Demo"; currency = "INR" } | ConvertTo-Json)
$bobWallet = Invoke-RestMethod -Method Post -Uri "$Gateway/api/v1/accounts" `
    -Headers @{ Authorization = "Bearer $custToken" } `
    -ContentType "application/json" `
    -Body (@{ ownerName = "Bob Demo"; currency = "INR" } | ConvertTo-Json)

$loan = Invoke-RestMethod -Method Post -Uri "$Gateway/api/v1/loans" `
    -Headers @{ Authorization = "Bearer $custToken" } `
    -ContentType "application/json" `
    -Body (@{ customerId = $customer.id; walletAccountId = $aliceWallet.id; currency = "INR"; principalAmount = 10000 } | ConvertTo-Json)
$disbursed = Invoke-RestMethod -Method Post -Uri "$Gateway/api/v1/loans/$($loan.id)/disburse" `
    -Headers @{ Authorization = "Bearer $officerToken"; "Idempotency-Key" = "demo-loan-$(Get-Random)" }
Write-Host "4. Disbursed 10,000 INR Loan onto General Ledger -> status=$($disbursed.status)." -ForegroundColor Green

$txKey = "demo-tx-$(Get-Random)"
$tx1 = Invoke-RestMethod -Method Post -Uri "$Gateway/api/v1/transactions/transfer" `
    -Headers @{ Authorization = "Bearer $custToken"; "Idempotency-Key" = $txKey } `
    -ContentType "application/json" `
    -Body (@{ fromAccountId = $aliceWallet.id; toAccountId = $bobWallet.id; amount = 300; description = "Demo split" } | ConvertTo-Json)
$txReplay = Invoke-RestMethod -Method Post -Uri "$Gateway/api/v1/transactions/transfer" `
    -Headers @{ Authorization = "Bearer $custToken"; "Idempotency-Key" = $txKey } `
    -ContentType "application/json" `
    -Body (@{ fromAccountId = $aliceWallet.id; toAccountId = $bobWallet.id; amount = 300; description = "Demo split" } | ConvertTo-Json)
Write-Host "5. Transferred 300 INR & replayed Idempotency-Key -> idempotentReplay=$($txReplay.idempotentReplay)." -ForegroundColor Green

$payout = Invoke-RestMethod -Method Post -Uri "$Gateway/api/v1/payments" `
    -Headers @{ Authorization = "Bearer $custToken"; "Idempotency-Key" = "demo-pay-$(Get-Random)" } `
    -ContentType "application/json" `
    -Body (@{ sourceAccountId = $aliceWallet.id; beneficiaryIban = "IN99HDFC0001"; currency = "INR"; amount = 250 } | ConvertTo-Json)
Write-Host "6. Executed External Payout Saga (Fraud check + Escrow + Bank Rail) -> state=$($payout.state)." -ForegroundColor Green

$sample = Invoke-RestMethod -Method Get -Uri "$Gateway/api/v1/recon/sample" `
    -Headers @{ Authorization = "Bearer $officerToken" }
$recon = Invoke-RestMethod -Method Post -Uri "$Gateway/api/v1/recon/run" `
    -Headers @{ Authorization = "Bearer $officerToken" } `
    -ContentType "application/json" `
    -Body ($sample | ConvertTo-Json -Depth 5)
Write-Host "7. Ran T+1 Settlement Recon -> matched=$($recon.matched_count), discrepancies=$($recon.discrepancy_count)." -ForegroundColor Green

$audit = Invoke-RestMethod -Method Get -Uri "$Gateway/api/v1/ledger/audit-check" `
    -Headers @{ Authorization = "Bearer $adminToken" }
Write-Host "8. Live Ledger Audit -> doubleEntryBalanced=$($audit.doubleEntryBalanced), accountingEquationBalanced=$($audit.accountingEquationBalanced)." -ForegroundColor Cyan
