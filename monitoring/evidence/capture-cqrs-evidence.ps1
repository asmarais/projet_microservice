$exe = 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe'
$out = 'C:\Users\HP\Documents\projet_microservice\monitoring\evidence\cqrs-event-store-evidence.txt'
$lines = New-Object System.Collections.Generic.List[string]
$lines.Add("CQRS event store + query model evidence - $(Get-Date -Format o)")
$lines.Add('Database: procurement_db on localhost:3306 (MySQL 8.0.44)')
$lines.Add('')

$queries = @(
  "SELECT global_index, aggregate_identifier, sequence_number, type, payload_type, time_stamp FROM domain_event_entry WHERE aggregate_identifier = '3' ORDER BY sequence_number;",
  "SELECT id_facture, montant_facture, montant_remise, archivee, date_derniere_modification_facture FROM invoices WHERE id_facture = 3;",
  "SELECT id, invoice_id, operator_id FROM invoice_operator_assignments WHERE invoice_id = 3;",
  "SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank;"
)
foreach ($q in $queries) {
  $lines.Add($q)
  $result = & $exe -uroot -proot -D procurement_db -e $q 2>$null | Out-String
  $lines.Add($result.Trim())
  $lines.Add('')
}
Set-Content -Path $out -Value $lines -Encoding UTF8
Get-Content $out
