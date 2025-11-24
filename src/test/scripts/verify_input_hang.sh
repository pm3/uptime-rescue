#!/bin/bash

BASE_URL="http://localhost:8080/uptime-rescue"
JOB_NAME="input_hang_job"

# Function to get running status (1=Available, 0=Busy/Stuck)
get_permits() {
  curl -s "$BASE_URL/state/$JOB_NAME" | jq -r '.running'
}

echo "=================================================="
echo " TEST 2: INPUT HANG (STDIN CLOSE FIX)"
echo "=================================================="

# Verify App knows about the job
HTTP_CODE=$(curl -s -o /dev/null -w "%{http_code}" "$BASE_URL/state/$JOB_NAME")
if [ "$HTTP_CODE" != "200" ]; then
  echo "❌ ERROR: App does not know about '$JOB_NAME' yet."
  echo "   Please RESTART the application to load the new config file."
  exit 1
fi

# Check Initial State
INITIAL=$(get_permits)
if [ "$INITIAL" != "1" ]; then
  echo "❌ ERROR: Job is already stuck (Permits: $INITIAL). Restart app."
  exit 1
fi

# Trigger the "Trap" Job
echo "👉 Starting job (executing 'read -r var')..."
curl -s -X POST "$BASE_URL/start/$JOB_NAME" -H "Content-Type: application/json" -d '{}' > /dev/null

# Wait
# WITH FIX: 'read' sees EOF immediately -> Finishes instantly.
# WITHOUT FIX: 'read' waits for user input -> Hangs forever.
echo "⏳ Waiting 3 seconds..."
sleep 3

# Check Result
FINAL=$(get_permits)
echo "Final Available Permits: $FINAL"

if [ "$FINAL" == "1" ]; then
  echo "✅ SUCCESS: Job finished immediately."
  echo "   The fix works! Java closed STDIN, so the script stopped waiting."
else
  echo "❌ FAILURE: Job is STUCK (Permits: 0)."
  echo "   The script is still waiting for user input."
  echo "   You must close 'p.getOutputStream()' in ExecProcess.java."
fi
