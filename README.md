# ChatApplication

Ovaj projekat je jednostavna (ali proširiva) mrežna chat aplikacija zasnovana na Java tehnologijama i biblioteci KryoNet (za efikasan TCP transport i serijalizaciju) za komunikaciju između klijenta i servera. Aplikacija omogućava pokretanje sopstvenog chat servera i povezivanje više klijentskih instanci radi razmene poruka u realnom vremenu (javnih, privatnih, multicast i sobnih). Pored konzolnog klijenta, uključuje i desktop grafički interfejs razvijen u čistom Java Swing‑u (JFrame, JTabbedPane, CardLayout, popup meniji, dinamičko dodavanje tabova).

## Pokretanje

### 1. Pokretanje servera

```bash
java -cp "bin;lib\kryonet-2.21-all.jar" rs.raf.pds.v4.z5.ChatServer 54555
```

### 2. Pokretanje klijentske GUI aplikacije

```bash
java -cp "bin;lib/kryonet-2.21-all.jar" rs.raf.pds.v4.z5.ChatClientGUI

```

## Funkcionalnosti desktop (Swing) aplikacije

### 1. Pokretanje i konfiguracija
- **Unos hosta, porta i korisničkog imena pre konekcije**.
- Dugmad: **Connect** / **Disconnect**.
- Automatsko slanje **Login** i **WhoRequest** poruka po uspešnoj konekciji.

### 2. Glavni prikaz (tabovi)
- **Tab “Info”** za sistemske/server poruke.
- **Tab “Public”** za javni chat.
- Dinamičko kreiranje:
  - **PM tabovi**: “PM @korisnik”
  - **Multicast tabovi**: “MC [user1,user2,…]” (sortirano)
  - **Room tabovi**: “Room #naziv”
- Automatsko prebacivanje režima slanja prema aktivnom tabu: **Public / Private / Multicast / Room**.

### 3. Lista korisnika
- Poseban panel sa listom trenutno online korisnika (automatsko osvežavanje preko **ListUsers** poruka).

### 4. Režimi slanja poruka
- **Public**: svima
- **Private**: jednom korisniku
- **Multicast**: lista korisnika (odvojenih zarezom)
- **Room**: konkretna soba
- Automatsko popunjavanje ciljnih polja iz aktivnog taba (PM, MC, Room).

### 5. Slanje poruka i osnovne komande
- Tekstualni unos + **Enter** ili klik na “Send”.
- Komande u input polju:
  - **/rooms**: listanje soba
  - **/room create|join|invite|more...**
- Posebna GUI dugmad za sobe: **rooms**, **room create**, **room join**, **room more**, **room invite**.

### 6. Chat sobe (Room) – RPC funkcionalnosti
- Kreiranje sobe (**create**).
- Pridruživanje (**join**) sa automatskim učitavanjem poslednjih N poruka (default 10).
- Pozivanje (**invite**) drugih korisnika (zarez lista).
- Učitavanje starijih poruka:
  - **more** (učitava starijih 10 prouka pre najstarije trenutno prikazane)
- Banner “=== Nema starijih poruka ===” kada nema više istorije.

### 7. Reply sistem
- Dvoklik na poruku otvara **reply kontekst**.
- Vizuelno: prvo linija “Reply to: […] excerpt”, zatim poruka sa prefiksom “↪︎”.

### 8. Edit poruka
- Desni klik (**popup meni**) “Edit this” na sopstvenoj poruci.
- Validacija vlasništva (samo svoje poruke).
- Slanje **EditMessageRequest** (PUBLIC, PM, MC, ROOM).
- Oznaka “(edited)” pojavljuje se posle teksta.
- Ažuriranje svih “Reply to:” prefiksa koji referenciraju izmenjenu poruku.

### 9. Istorija i prikaz
- **Public istorija**: server šalje sve po login-u (uključuje i edited reemit).
- **Room istorija**: prilikom ulaska u sobu, prikazuje se poslednjih 10 poruka, a pritiskom na **"More"** učitavaju se sledeće poruke po 10.

### 10. Multicast specifičnosti
- Primalac vidi multicast poruku u svom **PM** tabu ka pošiljaocu.
- Personalizovani edit: nakon slanja MC poruke pošiljalac može nezavisno editovati poruku u PM tabovima.





