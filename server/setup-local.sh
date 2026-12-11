#!/bin/bash
# Writes server/.dev.vars, which git ignores, with the devnet RPC URL and the fee-payer key.
#   ./setup-local.sh         creates a new fee-payer key (once) and uses it
#   ./setup-local.sh --own   asks for a fee-payer key you already have
#   ./setup-local.sh --rpc   replaces the devnet RPC URL only
#   ./setup-local.sh --coingecko   asks for the CoinGecko key only, and finds out which plan it is on
# It prints the fee payer's public address only, never a secret.
set -euo pipefail
cd "$(dirname "$0")"
umask 077

# Replaces one setting and keeps the others.
save() {
  local others=""
  if [ -f .dev.vars ]; then others=$(grep -v "^$1=" .dev.vars || true); fi
  printf "%s\n%s='%s'\n" "$others" "$1" "$2" | sed '/^$/d' > .dev.vars.new
  mv .dev.vars.new .dev.vars
}

# Stops unless the URL answers as Solana devnet: the genesis hash proves which network it is.
# The URL goes to curl over stdin, not as an argument.
check_devnet() {
  local genesis
  genesis=$(printf 'url = "%s"\n' "$1" | curl -s -m 15 -K - -H 'content-type: application/json' \
    -d '{"jsonrpc":"2.0","id":1,"method":"getGenesisHash"}' || true)
  if [[ "$genesis" != *EtWTRABZaYq6iMfeYKouRu166VU2xqa1wcaWoxPkrZBG* ]]; then
    echo "Stopped: that URL did not answer as Solana devnet. Nothing was changed."
    exit 1
  fi
}

if [ "${1:-}" = "--rpc" ]; then
  read -rsp "Paste the new devnet RPC URL (hidden as you type): " rpc
  echo
  check_devnet "$rpc"
  save RPC_URL "$rpc"
  echo "Ready. The new RPC URL answers as Solana devnet."
  exit 0
fi

if [ "${1:-}" = "--coingecko" ]; then
  read -rsp "Paste your CoinGecko API key (hidden as you type): " key
  echo
  if [[ ! "$key" =~ ^[A-Za-z0-9_-]{10,100}$ ]]; then
    echo "Stopped: that does not look like a CoinGecko key. Nothing was changed."
    exit 1
  fi
  # The key goes to curl over stdin, not as an argument.
  ping() {
    printf 'header = "%s: %s"\nurl = "https://%s/api/v3/ping"\n' "$1" "$key" "$2" |
      curl -s -o /dev/null -w '%{http_code}' -m 15 -K - || true
  }
  if [ "$(ping x-cg-demo-api-key api.coingecko.com)" = 200 ]; then plan=demo
  elif [ "$(ping x-cg-pro-api-key pro-api.coingecko.com)" = 200 ]; then plan=paid
  else
    echo "Stopped: CoinGecko did not accept that key. Nothing was changed."
    exit 1
  fi
  save COINGECKO_API_KEY "$key"
  save COINGECKO_PLAN "$plan"
  echo "Ready. CoinGecko accepted the key. Plan: $plan"
  exit 0
fi

if [ "${1:-}" = "--own" ]; then
  echo "Paste the path of the key file, or the key itself (hidden as you type):"
  read -rs key
  echo
  file="${key/#\~/$HOME}"
  if [ -f "$file" ]; then key=$(cat "$file"); fi
else
  file="$HOME/.config/thesis-capsule/fee-payer-devnet.json"
  if [ ! -f "$file" ]; then
    mkdir -p "$(dirname "$file")"
    solana-keygen new --no-bip39-passphrase --silent --outfile "$file" >/dev/null
    echo "Created a new devnet fee-payer key in $file"
  fi
  key=$(cat "$file")
fi

# Accepts the solana-keygen byte array or a base58 key, and gives back "<address> <byte array>".
if ! parsed=$(printf '%s' "$key" | node --input-type=module -e '
  import { createKeyPairSignerFromBytes, getBase58Encoder } from "@solana/kit";
  let text = "";
  for await (const chunk of process.stdin) text += chunk;
  text = text.trim();
  try {
    const bytes = new Uint8Array(text.startsWith("[") ? JSON.parse(text) : getBase58Encoder().encode(text));
    console.log((await createKeyPairSignerFromBytes(bytes)).address, JSON.stringify([...bytes]));
  } catch {
    process.exit(1);
  }
' 2>/dev/null); then
  echo "Stopped: that is not a key file or a key I can read. Nothing was changed."
  exit 1
fi

if [ -f .dev.vars ]; then default="the one already saved"; else default="the one in your Solana CLI settings"; fi
echo "Paste a devnet RPC URL (hidden as you type),"
read -rsp "or press Enter to use $default: " rpc
echo
if [ -z "$rpc" ] && [ -f .dev.vars ]; then
  rpc=$(sed -n "s/^RPC_URL='\(.*\)'$/\1/p" .dev.vars)
elif [ -z "$rpc" ]; then
  rpc=$(solana config get json_rpc_url | sed -n 's/^RPC URL: *\([^ ]*\).*/\1/p')
fi

check_devnet "$rpc"
save RPC_URL "$rpc"
save FEE_PAYER_KEY "${parsed#* }"
echo "Ready. Fee payer address: ${parsed%% *}"
