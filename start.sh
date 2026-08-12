#!/usr/bin/env bash
set -e
echo "Building..."
./mvnw clean package -q 2>/dev/null
echo "Starting ATM..."
java -jar target/atm-cli-1.0.0.jar 2>/dev/null
