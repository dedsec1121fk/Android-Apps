#!/bin/sh
# Original lightweight offline fantasy adventure for the DedSec Linux guest.
# No external assets, network, or proprietary game code.
set -f
if [ "$1" = "--self-test" ]; then
    printf 'DEDSEC_QUEST_OK\n'
    exit 0
fi
save="$HOME/.dedsec-quest-save"
level=1; xp=0; gold=0; hp=30; maxhp=30; potions=2; weapon=1; area=1
write_save() {
    (umask 077; printf '%s %s %s %s %s %s %s %s\n' "$level" "$xp" "$gold" "$hp" "$maxhp" "$potions" "$weapon" "$area" > "$save.tmp") && mv "$save.tmp" "$save"
}
load_save() {
    [ -f "$save" ] || return 1
    IFS=' ' read -r a b c d e f g h extra < "$save" || return 1
    [ -z "$extra" ] || return 1
    for v in "$a" "$b" "$c" "$d" "$e" "$f" "$g" "$h"; do
        case "$v" in ''|*[!0-9]*) return 1;; esac
        [ "${#v}" -le 6 ] || return 1
    done
    [ "$a" -ge 1 ] && [ "$a" -le 50 ] && [ "$e" -ge 30 ] &&
    [ "$d" -gt 0 ] && [ "$d" -le "$e" ] && [ "$g" -ge 1 ] &&
    [ "$h" -ge 1 ] && [ "$h" -le 4 ] || return 1
    level=$a; xp=$b; gold=$c; hp=$d; maxhp=$e; potions=$f; weapon=$g; area=$h
}
rand() {
    n=$(od -An -N2 -tu2 /dev/urandom 2>/dev/null | tr -d ' ')
    case "$n" in ''|*[!0-9]*) n=7;; esac
    echo $((n % $1))
}
status() { printf '\nLevel %s | XP %s/%s | HP %s/%s | Gold %s | Potions %s | Blade +%s\n' "$level" "$xp" "$((level*12))" "$hp" "$maxhp" "$gold" "$potions" "$weapon"; }
heal() {
    if [ "$potions" -le 0 ]; then echo "No potions."; return; fi
    potions=$((potions-1)); hp=$((hp+16)); [ "$hp" -le "$maxhp" ] || hp=$maxhp
    echo "You drink a healing potion."
}
battle() {
    case "$area" in
      1) enemy="Marsh wolf";;
      2) enemy="Ruins guardian";;
      3) enemy="Ash knight";;
      4) enemy="Obsidian dragon";;
    esac
    ehp=$((8+area*7+level*2)); echo "A $enemy appears!"
    while [ "$ehp" -gt 0 ] && [ "$hp" -gt 0 ]; do
        printf '\n%s HP: %s | Your HP: %s\n1 Attack  2 Potion  3 Retreat\n> ' "$enemy" "$ehp" "$hp"
        read -r action || exit 0
        case "$action" in
          1) damage=$((weapon*3+level+$(rand 5))); ehp=$((ehp-damage)); echo "You strike for $damage.";;
          2) heal;;
          3) echo "You retreat to town."; return;;
          *) continue;;
        esac
        if [ "$ehp" -gt 0 ]; then
            hit=$((area+$(rand 4))); hp=$((hp-hit)); echo "$enemy hits for $hit."
        fi
    done
    if [ "$hp" -le 0 ]; then
        hp=$maxhp; gold=$((gold/2)); echo "You awaken at the inn. Half your gold is lost."; return
    fi
    reward=$((area*6+$(rand 5))); gold=$((gold+reward)); xp=$((xp+area*5))
    echo "Victory! +$reward gold."
    while [ "$level" -lt 50 ] && [ "$xp" -ge "$((level*12))" ]; do
        xp=$((xp-level*12)); level=$((level+1)); maxhp=$((maxhp+5)); hp=$maxhp
        echo "Level up! Level $level."
    done
    if [ "$area" -eq 4 ]; then echo "The Obsidian dragon is defeated. Your quest is complete!"; write_save; fi
}
printf '\033[2J\033[HDEDSEC QUEST: THE OBSIDIAN CROWN\n'
if [ -f "$save" ]; then printf 'Load saved quest? [y/N] '; read -r ans || exit 0; [ "$ans" != y ] || load_save || echo "Save invalid; starting a new quest."; fi
while :; do
    status
    printf '1 Hunt  2 Travel  3 Shop  4 Inn  5 Save  6 Exit\n> '
    read -r choice || exit 0
    case "$choice" in
      1) battle;;
      2) printf '1 Marsh (any)  2 Ruins (Lv3)  3 Ashlands (Lv6)  4 Dragon keep (Lv10)\n> '; read -r dest || exit 0
         case "$dest" in 1) area=1;; 2) [ "$level" -ge 3 ] && area=2 || echo "Requires level 3";; 3) [ "$level" -ge 6 ] && area=3 || echo "Requires level 6";; 4) [ "$level" -ge 10 ] && area=4 || echo "Requires level 10";; esac;;
      3) cost=$((weapon*12)); printf '1 Potion (6g)  2 Improve blade (%sg)\n> ' "$cost"; read -r item || exit 0
         case "$item" in 1) if [ "$gold" -ge 6 ]; then gold=$((gold-6)); potions=$((potions+1)); else echo "Not enough gold."; fi;; 2) if [ "$gold" -ge "$cost" ]; then gold=$((gold-cost)); weapon=$((weapon+1)); else echo "Not enough gold."; fi;; esac;;
      4) if [ "$gold" -ge 3 ]; then gold=$((gold-3)); hp=$maxhp; echo "Restored."; else echo "The inn costs 3 gold."; fi;;
      5) write_save && echo "Quest saved.";;
      6) printf 'Save before exit? [y/N] '; read -r ans || exit 0; [ "$ans" != y ] || write_save; exit 0;;
    esac
done
