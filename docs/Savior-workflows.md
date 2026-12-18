# Android Savior backup jobs / Εργασίες αντιγράφων Android Savior

Use Python 3.9 or later. Give Termux access to the shared folders you select with
`termux-setup-storage`. Choose an output folder outside all source folders.
A job runs on the phone or computer that owns those files.

Χρειάζεται Python 3.9 ή νεότερη. Δώσε στο Termux πρόσβαση με
`termux-setup-storage`. Επίλεξε προορισμό έξω από τους φακέλους πηγής.
Η εργασία εκτελείται στη συσκευή που περιέχει τα αρχεία.

## Launcher ZIP / Αντίγραφο εκκινητή

In DedSec Launcher, export a layout ZIP to Downloads. Use the actual filename if Android has renamed it. Each command below works independently. Use a new destination for each extraction or backup.

Στον DedSec Launcher εξήγαγε το ZIP διάταξης στις Λήψεις. Αν το Android άλλαξε το όνομα, χρησιμοποίησε το πραγματικό όνομα. Οι εντολές εκτελούνται ανεξάρτητα. Για κάθε εξαγωγή ή αντίγραφο επίλεξε νέο προορισμό.

```sh
layout="$HOME/storage/downloads/DedSecLauncher-Layout.zip"
python "Android Savior.py" launcher "$layout"
python "Android Savior.py" launcher "$layout" --extract "$HOME/launcher-review"
python "Android Savior.py" backup "$HOME/launcher-backup.zip" --launcher "$layout"
python "Android Savior.py" verify "$HOME/launcher-backup.zip"
```

The launcher command checks paths, sizes, layout structure and ZIP CRCs for schemas 2 and 3. It cannot authenticate the source or test the private notebook passphrase. Use trusted exports. Extracted ordinary notes and drafts are readable. The private notebook stays encrypted. To apply settings, use Launcher Import with the original inner layout ZIP. This does not read other apps’ private data.

Η εντολή launcher ελέγχει διαδρομές, μεγέθη, δομή και CRC για τις εκδόσεις 2 και 3 του ZIP. Δεν πιστοποιεί την προέλευση ούτε ελέγχει το συνθηματικό. Χρησιμοποίησε αξιόπιστα αντίγραφα. Οι κανονικές σημειώσεις και τα πρόχειρα διαβάζονται μετά την εξαγωγή. Το ιδιωτικό σημειωματάριο παραμένει κρυπτογραφημένο. Για επαναφορά χρησιμοποίησε την εισαγωγή στον εκκινητή με το αρχικό εσωτερικό ZIP. Δεν διαβάζονται ιδιωτικά δεδομένα άλλων εφαρμογών.

## Local / Τοπικά

```sh
python "Android Savior.py" backup-set ~/backups ~/storage/dcim ~/storage/pictures --apks --root
python "Android Savior.py" verify ~/backups/SET/portable.zip
python "Android Savior.py" restore ~/backups/SET/portable.zip ~/restored
```

Replace SET with the generated folder name. Omit --root on unrooted phones.
Portable contains the selected files and optional readable APKs. Root-assisted
adds installed APKs, game OBBs, and Magisk module names. Restore extracts to a
fresh directory. Reinstall split APK sets with a compatible Android installer.
Use each app’s export for its private data. Use the account provider’s own
migration flow for passwords and passkeys. Check the manifest warnings.

Αντικατάστησε το SET με το όνομα του αντιγράφου. Χωρίς root παράλειψε το --root.
Το portable περιέχει επιλεγμένα αρχεία και προαιρετικά αναγνώσιμα APK.
Το root-assisted περιέχει APK, επεκτάσεις παιχνιδιών OBB και ονόματα μονάδων
Magisk. Η επαναφορά εξάγει σε νέο φάκελο. Για ιδιωτικά δεδομένα χρησιμοποίησε
την εξαγωγή της εφαρμογής και για passkeys τη μεταφορά του παρόχου.

## Create a job in Android / Δημιουργία εργασίας στο Android

In Android Savior, choose **Create backup workflow** and pick a destination.
Enter paths that Termux can read and choose **Export job JSON**. The app copies
the APK and root checkbox choices into the job. Connect the chosen provider
in Termux using the command below, then run the saved job with
`python "Android Savior.py" workflow AndroidSavior-job.json`.

Στο Android Savior πάτησε **Δημιουργία εργασίας αντιγράφων** και επίλεξε
προορισμό. Βάλε διαδρομές που διαβάζει το Termux και πάτησε
**Εξαγωγή εργασίας JSON**. Οι επιλογές APK και root αντιγράφονται στην εργασία.
Σύνδεσε τον πάροχο στο Termux και εκτέλεσε την αποθηκευμένη εργασία.

## Google Drive / Cloudflare R2

Install rclone. Run cloud-connect to set up a Drive or R2 (S3) remote, then a
crypt remote over that location. Keep a separate copy of the crypt configuration.
Cloudflare Tunnel (cloudflared) provides connectivity. R2 stores the backup.

Εγκατάστησε rclone. Με το cloud-connect ρύθμισε Drive ή R2 (S3) και έπειτα
ένα crypt remote πάνω στον προορισμό. Φύλαξε χωριστά τις ρυθμίσεις crypt.
Το cloudflared παρέχει σύνδεση, ενώ το R2 αποθηκεύει τα αντίγραφα.

```sh
python "Android Savior.py" cloud-connect
python "Android Savior.py" create-workflow job.json ~/backups ~/storage/dcim --provider rclone --remote encrypted:phone
python "Android Savior.py" workflow job.json
```

## GitHub / GitLab

Install git, age, and gh or glab. Generate your own age key with age-keygen and
keep the private identity on a separate device. Use its public recipient in the
job. Select a private repository you own. Each successful job pushes an
independent snapshot branch. Provider storage limits and quotas still apply.
The machine running the job needs Git HTTPS credentials for the selected host.

Εγκατάστησε git, age και gh ή glab. Δημιούργησε κλειδί με age-keygen, φύλαξε το
ιδιωτικό κλειδί σε άλλη συσκευή και βάλε μόνο τον δημόσιο παραλήπτη στην εργασία.
Επίλεξε δικό σου ιδιωτικό αποθετήριο. Κάθε εκτέλεση δημιουργεί νέο κλάδο
αντιγράφου και ισχύουν τα όρια του παρόχου.

```sh
python "Android Savior.py" git-connect github
python "Android Savior.py" create-workflow git-job.json ~/backups ~/storage/pictures --provider github --repository OWNER/PRIVATE-REPO --age-recipient AGE_PUBLIC_RECIPIENT
python "Android Savior.py" workflow git-job.json
```

For GitLab substitute gitlab in both commands. For recovery check out the
snapshot branch in a fresh directory, concatenate chunks in filename order,
decrypt with your identity, and verify. Repeat for root-assisted.zip if present.

Για GitLab βάλε gitlab και στις δύο εντολές. Για ανάκτηση άνοιξε τον κλάδο του
αντιγράφου σε νέο φάκελο, ένωσε τα τμήματα με τη σειρά του ονόματος,
αποκρυπτογράφησε με το κλειδί και κάνε έλεγχο.

```sh
cat portable.zip.age.* | age -d -i /path/to/identity -o portable.zip
python "Android Savior.py" verify portable.zip
```

A local scheduler can run the same workflow command periodically while the
phone has storage and network access. The ordinary local ZIP remains plaintext.

Μπορείς να προγραμματίσεις τοπικά την ίδια εντολή όταν η συσκευή έχει χώρο
και σύνδεση. Το τοπικό ZIP παραμένει μη κρυπτογραφημένο.


If root access fails after the portable ZIP is created, the workflow uploads
and verifies the portable ZIP and returns a nonzero exit status for the
missing root backup. The log shows the verified remote destination.

Αν αποτύχει η πρόσβαση root μετά τη δημιουργία του φορητού ZIP, η εργασία
ανεβάζει και επαληθεύει το φορητό ZIP και επιστρέφει κωδικό αποτυχίας για το
αντίγραφο root. Το αρχείο καταγραφής δείχνει τον επαληθευμένο προορισμό.
