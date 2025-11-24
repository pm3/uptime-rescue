#!/bin/bash

BASE_URL="http://localhost:8080/uptime-rescue"
JOB_NAME="deadlock_job"

# Function to reset/check state
check_status() {
  local status=$(curl -s "$BASE_URL/state/$JOB_NAME" | jq '.running')
  echo "$status"
}

echo "=================================================="
echo " TEST 1: STREAM BUFFER DEADLOCK (flood_stderr.sh)"
echo "=================================================="

# 1. Check Initial State
INITIAL=$(check_status)
echo "Initial Available Permits: $INITIAL"

if [ "$INITIAL" != "1" ]; then
  echo "❌ ERROR: System is not clean. Permits should be 1. Restart the app."
  exit 1
fi

# 2. Trigger the Deadlock Job
echo "👉 Starting job..."
curl -s -X POST "$BASE_URL/start/$JOB_NAME" -H "Content-Type: application/json" -d '{}' > /dev/null

# 3. Wait
# The script writes 100KB.
# WITH FIX: Takes ~0.1 seconds.
# WITHOUT FIX: Hangs forever.
echo "⏳ Waiting 5 seconds..."
sleep 5

# 4. Check Result
FINAL=$(check_status)
echo "Final Available Permits: $FINAL"

if [ "$FINAL" == "1" ]; then
  echo "✅ SUCCESS: Job finished successfully."
  echo "   The 'CompletableFuture' fix is working. Streams were read in parallel."
else
  echo "❌ FAILURE: Job is STUCK (Permits: 0)."
  echo "   The Application is waiting for stdout, but the Script is paused waiting for stderr."
  echo "   Deadlock confirmed."
fi