#!/bin/sh
# Creates demo accounts and transactions for a local stack. Goes through the public API, so every
# balance has its ledger and audit entries. Safe to run again: each request keeps the same
# idempotency key, so the backend repeats the first result and moves no money.
set -eu

: "${API_URL:?API_URL must be set}"

if [ -z "${DEMO_PASSWORD:-}" ]; then
  echo "DEMO_PASSWORD is not set, so no demo data was created"
  exit 0
fi
case $DEMO_PASSWORD in
  *[\"\\]*) echo 'DEMO_PASSWORD must not contain " or \' >&2; exit 1 ;;
esac

# post PATH TOKEN IDEMPOTENCY_KEY < JSON
post() {
  curl -sS --fail-with-body -X POST "$API_URL$1" -H 'Content-Type: application/json' \
    ${2:+-H "Authorization: Bearer $2"} ${3:+-H "Idempotency-Key: $3"} --data @-
}

# json_value NAME < JSON: the text value with that name
json_value() {
  sed -n "s/.*\"$1\":\"\([^\"]*\)\".*/\1/p"
}

login() {
  printf '{"email":"%s@example.com","password":"%s"}' "$1" "$DEMO_PASSWORD" | post /auth/login "" ""
}

# token_of USERNAME: signs in, and registers the account first if that fails
token_of() {
  if ! response=$(login "$1" 2> /dev/null); then
    printf '{"username":"%s","email":"%s@example.com","password":"%s"}' "$1" "$1" "$DEMO_PASSWORD" \
      | post /auth/register "" "" > /dev/null \
      || echo "Could not register $1. Was it created with a different DEMO_PASSWORD?" >&2
    response=$(login "$1")
  fi
  printf '%s' "$response" | json_value token
}

wallet_of() {
  curl -sS --fail-with-body "$API_URL/wallets" -H "Authorization: Bearer $1" | json_value id
}

# top_up TOKEN WALLET KEY AMOUNT
top_up() {
  printf '{"amount":"%s"}' "$4" | post "/wallets/$2/top-ups" "$1" "$3" > /dev/null
}

# transfer TOKEN WALLET KEY RECIPIENT AMOUNT NOTE
transfer() {
  printf '{"fromWalletId":"%s","toUsername":"%s","amount":"%s","note":"%s"}' "$2" "$4" "$5" "$6" \
    | post /transfers "$1" "$3" > /dev/null
}

an=$(token_of demo.an)
binh=$(token_of demo.binh)
chi=$(token_of demo.chi)
an_wallet=$(wallet_of "$an")
binh_wallet=$(wallet_of "$binh")
chi_wallet=$(wallet_of "$chi")

top_up "$an" "$an_wallet" demo-an-1 5000000
top_up "$binh" "$binh_wallet" demo-binh-1 3000000
top_up "$chi" "$chi_wallet" demo-chi-1 1000000
transfer "$an" "$an_wallet" demo-an-2 demo.binh 450000 "Tiền ăn trưa cả tuần"
transfer "$binh" "$binh_wallet" demo-binh-2 demo.chi 1200000 "Góp tiền thuê nhà"
transfer "$chi" "$chi_wallet" demo-chi-2 demo.an 85000 "Trả tiền cà phê"
transfer "$an" "$an_wallet" demo-an-3 demo.chi 300000 "Quà sinh nhật"
top_up "$an" "$an_wallet" demo-an-4 500000

echo "Demo accounts are ready: demo.an, demo.binh, demo.chi (@example.com)"
