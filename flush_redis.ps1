$client = New-Object System.Net.Sockets.TcpClient('127.0.0.1', 6379)
$stream = $client.GetStream()
$bytes = [System.Text.Encoding]::ASCII.GetBytes("FLUSHALL`r`n")
$stream.Write($bytes, 0, $bytes.Length)
$stream.Flush()
$client.Close()
Write-Host "SUCCESS: Redis Cache Flushed Completely!"
