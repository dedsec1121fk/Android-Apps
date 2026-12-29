# Launcher 3.3.149 and Terminal 0.13

The launcher and standalone Terminal use the same output folders in the phone’s Downloads app.

| Tool | Folder inside Downloads |
| --- | --- |
| QR Code Generator | QR Codes |
| File Converter | File Converter / output format |
| Tree Explorer text export | Tree Explorer |
| Python pdf() and shell exports | DedSec Terminal |

Use **Save to Downloads** in the shell toolbar for a file you created. Enter its path relative to $HOME. For example, run `echo hello > report.txt`, then enter `report.txt` in the dialog. For Python, `pdf("Hello")` saves a PDF automatically. Repeated saves get distinct names. Archive extraction publishes the extracted files in their subfolders. The phone may show the folder as Download in a file manager.

On Android 8 and 9 allow storage access to save automatically. If copying fails, use **Export file** in the tool to retrieve the private copy. Browse folders in **Export file**, then pick a filename. Repeated QR codes and Tree Explorer reports keep separate private copies even when Downloads access is denied. Existing files from earlier versions, imports, notes, game progress and vault backups stay private unless you export them.

# Launcher 3.3.149 και Terminal 0.13

Ο launcher και το αυτόνομο Terminal χρησιμοποιούν τους ίδιους φακέλους στις Λήψεις του τηλεφώνου. Οι κωδικοί QR αποθηκεύονται στο QR Codes, οι μετατροπές στο File Converter ανά μορφή και οι αναφορές στο Tree Explorer. Η αποσυμπίεση διατηρεί τους υποφακέλους. Τα PDF της Python και οι εξαγωγές του κελύφους αποθηκεύονται στο DedSec Terminal.

Στο κέλυφος επίλεξε **Αποθήκευση στις Λήψεις** και δώσε τη διαδρομή ως προς το $HOME. Για παράδειγμα, μετά την εντολή `echo hello > report.txt` πληκτρολόγησε `report.txt` στο παράθυρο. Στην Python η εντολή `pdf("Γεια")` αποθηκεύει το PDF αυτόματα. Οι επαναλήψεις παίρνουν διαφορετικό όνομα.

Στο Android 8 και 9 δώσε άδεια αποθήκευσης. Αν αποτύχει η αντιγραφή, επίλεξε **Εξαγωγή αρχείου** από το εργαλείο. Στην **Εξαγωγή αρχείου** άνοιξε τον φάκελο και επίλεξε αρχείο. Οι κωδικοί QR και οι αναφορές Tree Explorer διατηρούν ξεχωριστά ιδιωτικά αντίγραφα ακόμη και χωρίς άδεια. Τα προηγούμενα αρχεία, οι εισαγωγές, οι σημειώσεις, η πρόοδος παιχνιδιών και τα αντίγραφα κωδικών παραμένουν ιδιωτικά μέχρι να τα εξαγάγεις.
