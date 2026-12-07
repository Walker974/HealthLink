#!/usr/bin/env bash
# Loads demo data THROUGH THE HOSPITAL SERVICE'S API (never directly into a database).
# So every row creates real Microhooks events: the map fills its copies and the
# maintenance service opens tickets for the broken machines, by themselves.
#
# Start the services first (sinks before the source the very first time), then:
#   ./scripts/seed.sh            (uses http://localhost:8081)
set -euo pipefail
API="${HOSPITAL_API:-http://localhost:8081}"

# Prints the id of the hospital with this code (empty if not found)
hospital_id() {
  curl -fsS "$API/api/hospitals" | grep -o "\"id\":[0-9]*,\"code\":\"$1\"" | head -1 | sed 's/"id":\([0-9]*\).*/\1/'
}

# hospital CODE NAME CITY ADDRESS LAT LNG
hospital() {
  if [ -z "$(hospital_id "$1")" ]; then
    curl -fsS -o /dev/null -X POST "$API/api/hospitals" -H 'Content-Type: application/json' \
      -d "{\"code\":\"$1\",\"name\":\"$2\",\"city\":\"$3\",\"address\":\"$4\",\"latitude\":$5,\"longitude\":$6}"
    echo "  + hospital $2"
  fi
}

# machine HOSPITAL_CODE SERIAL MODEL TYPE STATUS COST
machine() {
  local hid; hid="$(hospital_id "$1")"
  local body
  body=$(curl -fsS -X POST "$API/api/equipment" -H 'Content-Type: application/json' \
    -d "{\"serialNumber\":\"$2\",\"model\":\"$3\",\"imagingType\":\"$4\",\"hospitalId\":$hid,\"purchaseCost\":$6}")
  local eid; eid=$(echo "$body" | grep -o '"id":[0-9]*' | head -1 | cut -d: -f2)
  if [ -z "$eid" ]; then echo "  = machine $2 already exists"; return; fi
  echo "  + machine $2 ($4)"
  # Machines start AVAILABLE; changing the status afterwards fires the @Track rules (EquipmentDown)
  if [ "$5" != "AVAILABLE" ]; then
    curl -fsS -o /dev/null -X PATCH "$API/api/equipment/$eid/status" -H 'Content-Type: application/json' -d "{\"status\":\"$5\"}"
    echo "      -> status $5"
  fi
}

echo "Hospitals"
hospital HAY_RIAD   "Hay Riad Regional Hospital"   "Rabat"      "Hay Riad"         33.9590 -6.8670
hospital AGDAL      "Agdal Medical Centre"         "Rabat"      "Agdal"            33.9970 -6.8490
hospital SALE       "Salé Al Jadida Hospital"      "Sale"       "Salé Al Jadida"   34.0330 -6.7600
hospital SAIS       "Fès Saïs Regional Hospital"   "Fes"        "Saïs"             34.0230 -5.0050
hospital MEKNES     "Meknès Provincial Hospital"   "Meknes"     "Hamria"           33.8950 -5.5550
hospital IFRANE     "Ifrane Provincial Hospital"   "Ifrane"     "Ifrane"           33.5300 -5.1100
hospital MAARIF     "Maarif Regional Hospital"     "Casablanca" "Maarif"           33.5800 -7.6350
hospital AIN_SEBAA  "Ain Sebaa Hospital"           "Casablanca" "Ain Sebaa"        33.6050 -7.5300

echo "Imaging equipment"
machine HAY_RIAD  HR-MRI-1 "Siemens Magnetom 1.5T" MRI  AVAILABLE      1200000
machine HAY_RIAD  HR-MRI-2 "GE Signa 3T"           MRI  OUT_OF_SERVICE 2100000
machine HAY_RIAD  HR-CT-1  "Philips Incisive CT"   CT   AVAILABLE       800000
machine HAY_RIAD  HR-XR-1  "Carestream DRX"        XRAY AVAILABLE       150000
machine AGDAL     AG-MRI-1 "Siemens Magnetom 1.5T" MRI  AVAILABLE      1200000
machine AGDAL     AG-CT-1  "Canon Aquilion"        CT   AVAILABLE       750000
machine SALE      SA-XR-1  "Fujifilm FDR"          XRAY AVAILABLE       140000
machine SALE      SA-US-1  "GE Logiq"              US   OUT_OF_SERVICE   60000
machine SAIS      FS-MRI-1 "Philips Ingenia 1.5T"  MRI  AVAILABLE      1100000
machine SAIS      FS-CT-1  "Siemens Somatom"       CT   OUT_OF_SERVICE  820000
machine MEKNES    MK-CT-1  "GE Revolution"         CT   AVAILABLE       780000
machine IFRANE    IF-XR-1  "Carestream DRX"        XRAY AVAILABLE       150000
machine MAARIF    MA-MRI-1 "Siemens Magnetom 3T"   MRI  AVAILABLE      2300000
machine MAARIF    MA-CT-1  "Canon Aquilion"        CT   AVAILABLE       750000
machine AIN_SEBAA AS-US-1  "Mindray Resona"        US   AVAILABLE        55000

echo "Done. Try: curl \"http://localhost:8080/api/map/hospitals?imagingType=MRI&lat=33.97&lng=-6.85\""
