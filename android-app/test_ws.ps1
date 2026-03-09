$ws = New-Object System.Net.WebSockets.ClientWebSocket
$uri = New-Object System.Uri("ws://127.0.0.1:8765")
$cts = New-Object System.Threading.CancellationTokenSource
$task = $ws.ConnectAsync($uri, $cts.Token)
$task.Wait()

if ($ws.State -eq "Open") {
    Write-Host "Connected successfully."
    
    # Read welcome message
    $buffer = New-Object byte[] 1024
    $segment = New-Object System.ArraySegment[byte]($buffer)
    $recvTask = $ws.ReceiveAsync($segment, $cts.Token)
    $recvTask.Wait()
    $count = $recvTask.Result.Count
    if ($count -eq $null) { $count = 100 }
    $msg = [System.Text.Encoding]::UTF8.GetString($buffer, 0, $count)
    Write-Host "Received: $msg"

    # Send ping
    $cmd = "ping"
    Write-Host "Sending: $cmd"
    $bytes = [System.Text.Encoding]::UTF8.GetBytes($cmd)
    $segmentSend = New-Object System.ArraySegment[byte]($bytes)
    $sendTask = $ws.SendAsync($segmentSend, [System.Net.WebSockets.WebSocketMessageType]::Text, $true, $cts.Token)
    $sendTask.Wait()

    # Read pong
    $buffer2 = New-Object byte[] 1024
    $segment2 = New-Object System.ArraySegment[byte]($buffer2)
    $recvTask2 = $ws.ReceiveAsync($segment2, $cts.Token)
    $recvTask2.Wait()
    $count2 = $recvTask2.Result.Count
    if ($count2 -eq $null) { $count2 = 100 }
    $msg2 = [System.Text.Encoding]::UTF8.GetString($buffer2, 0, $count2)
    Write-Host "Received: $msg2"

    # Send swipe_up
    $cmd3 = "swipe_up"
    Write-Host "Sending: $cmd3"
    $bytes = [System.Text.Encoding]::UTF8.GetBytes($cmd3)
    $segmentSend3 = New-Object System.ArraySegment[byte]($bytes)
    $sendTask3 = $ws.SendAsync($segmentSend3, [System.Net.WebSockets.WebSocketMessageType]::Text, $true, $cts.Token)
    $sendTask3.Wait()

    # Read ack
    $buffer4 = New-Object byte[] 1024
    $segment4 = New-Object System.ArraySegment[byte]($buffer4)
    $recvTask4 = $ws.ReceiveAsync($segment4, $cts.Token)
    $recvTask4.Wait()
    
    $ws.CloseAsync([System.Net.WebSockets.WebSocketCloseStatus]::NormalClosure, "Done", $cts.Token).Wait()
}
else {
    Write-Host "Failed to connect. State: $($ws.State)"
}
