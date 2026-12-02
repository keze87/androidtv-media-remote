#!/usr/bin/env bash
set -euo pipefail

APK_PATH="app/build/outputs/apk/release/app-release.apk"

if ! command -v adb >/dev/null 2>&1; then
  echo "Error: 'adb' no está instalado o no se encuentra en el PATH."
  exit 1
fi

SERIALS=()
LABELS=()

while IFS= read -r line; do
  [[ -z "$line" || "$line" == "List of devices attached"* ]] && continue

  serial=$(awk '{print $1}' <<< "$line")
  state=$(awk '{print $2}' <<< "$line")

  if [[ "$state" == "device" ]]; then
    model=$(grep -oE 'model:[^ ]+' <<< "$line" | cut -d: -f2 || true)
    if [[ "$serial" == *:* ]]; then
      tipo="TCP"
    else
      tipo="USB"
    fi
    SERIALS+=("$serial")
    LABELS+=("[$tipo] $serial${model:+ ($model)}")
  fi
done < <(adb devices -l)

LABELS+=("Conectar nuevo dispositivo por TCP...")
LABELS+=("Salir")

echo "Seleccioná el dispositivo destino:"
PS3="Opción: "
TARGET=""

select opt in "${LABELS[@]}"; do
  idx=$((REPLY - 1))

  if [[ "$opt" == "Salir" ]]; then
    exit 0
  elif [[ "$opt" == "Conectar nuevo dispositivo por TCP..." ]]; then
    read -rp "Ingresá IP[:PUERTO] (ej. 192.168.1.50 o 192.168.1.50:41235): " input_addr
    [[ -z "$input_addr" ]] && { echo "Dirección vacía."; exit 1; }
    [[ "$input_addr" != *:* ]] && input_addr="${input_addr}:5555"

    echo "==> Conectando a $input_addr..."
    adb connect "$input_addr"

    if ! adb devices | grep -qE "^${input_addr}[[:space:]]+device$"; then
      echo "Error: No se pudo conectar a $input_addr."
      exit 1
    fi
    TARGET="$input_addr"
    break
  elif (( idx >= 0 && idx < ${#SERIALS[@]} )); then
    TARGET="${SERIALS[$idx]}"
    break
  else
    echo "Opción inválida, intentá de nuevo."
  fi
done

echo "==> Target seleccionado: $TARGET"
echo "==> Compilando el módulo :app (Release)..."
chmod +x ./gradlew
./gradlew --stacktrace :app:assembleRelease

if [[ ! -f "$APK_PATH" ]]; then
  echo "Error: No se encontró el APK en $APK_PATH"
  exit 1
fi

echo "==> Instalando $APK_PATH en $TARGET..."
adb -s "$TARGET" install -r "$APK_PATH"

echo "==> ¡Instalación completada!"