#!/bin/sh
# Draws all cities and their streets, the tea gardens and the paddies anew. Needs python3 with numpy and opencv, node with playwright, and internet for the elevation data.
# usage: tools/cities/make.sh <empty work folder>
set -e
cd "$(dirname "$0")"
node landmarks.js "$1"
python3 cities.py "$1"
node street.js "$1"
python3 street.py "$1"
python3 tea.py "$1"
python3 sawah.py "$1"
