#!/bin/bash
# This script writes 2000 lines to stderr (~100KB, enough to fill the pipe buffer)
# BEFORE writing to stdout.
for i in {1..2000}
do
  echo "CRITICAL_ERROR_LOG_LINE_$i: This is a simulation of a verbose failure in the subsystem." >&2
done

echo "##start-param status"
echo "finished"
echo "##end"
