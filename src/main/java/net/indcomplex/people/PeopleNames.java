/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.people;

import java.util.Map;
import java.util.Random;

/** Region-fitting person names (first names; last names come from the nation or the lists below). */
public final class PeopleNames {
    private PeopleNames() {}
    static final Map<String, String[]> FIRST = Map.ofEntries(
        Map.entry("ostrand", new String[]{"Anton", "Boris", "Dmitri", "Emil", "Franz", "Gregor", "Henrik", "Igor", "Jan", "Karel", "Lukas", "Marek", "Nikolai", "Otto", "Pavel", "Radek", "Stefan", "Tomas", "Viktor", "Wenzel", "Zoran", "Anna", "Brigita", "Dana", "Elena", "Frida", "Galina", "Hana", "Irena", "Jana", "Katya", "Lida", "Marta", "Nadia", "Olga", "Petra", "Rosa", "Sonja", "Tanja", "Vera", "Zofia"}),
        Map.entry("valemont", new String[]{"Alessandro", "Bruno", "Carlo", "Dario", "Enzo", "Fabio", "Giorgio", "Luca", "Marco", "Nico", "Paolo", "Renzo", "Sergio", "Tullio", "Vito", "Matteo", "Andre", "Remy", "Alain", "Jules", "Giulia", "Chiara", "Elena", "Francesca", "Gina", "Lucia", "Marta", "Nicoletta", "Paola", "Rosa", "Silvia", "Teresa", "Vittoria", "Camille", "Colette", "Ines", "Livia", "Bianca"}),
        Map.entry("red_mesa", new String[]{"Kwame", "Kofi", "Kwesi", "Ibrahim", "Moussa", "Amadou", "Seydou", "Tunde", "Chidi", "Emeka", "Femi", "Segun", "Sekou", "Yaw", "Musa", "Bakary", "Idris", "Jomo", "Kojo", "Mamadou", "Oumar", "Sani", "Abena", "Adwoa", "Aminata", "Amara", "Awa", "Bintou", "Chioma", "Fatou", "Folake", "Habiba", "Kadija", "Mariama", "Nana", "Ngozi", "Rokia", "Sade", "Yaa", "Zainab", "Efua"}),
        Map.entry("verdant", new String[]{"Alejandro", "Andres", "Camilo", "Carlos", "Diego", "Esteban", "Fabio", "Gustavo", "Hernan", "Joao", "Julio", "Luis", "Mateo", "Nelson", "Pedro", "Rafael", "Santiago", "Tiago", "Ulises", "Wilson", "Ana", "Beatriz", "Camila", "Carolina", "Daniela", "Elena", "Fernanda", "Gabriela", "Isabel", "Juana", "Lucia", "Marisol", "Natalia", "Paula", "Rosa", "Sofia", "Valentina", "Ximena", "Yolanda", "Paloma"}),
        Map.entry("ironhaven", new String[]{"Alasdair", "Angus", "Bjorn", "Callum", "Duncan", "Erik", "Fergus", "Gunnar", "Hamish", "Ivar", "Knut", "Lars", "Magnus", "Niels", "Olaf", "Rory", "Sigurd", "Torvald", "Ulf", "Wallace", "Agnes", "Astrid", "Birgit", "Brenna", "Elspeth", "Freya", "Greta", "Ingrid", "Isla", "Kirsten", "Liv", "Maren", "Morag", "Ragna", "Sigrid", "Signe", "Thora", "Ylva", "Eilidh", "Marit"}),
        Map.entry("brinehold", new String[]{"Ambrose", "Barnaby", "Cuthbert", "Darnell", "Elias", "Fitzgerald", "Gideon", "Hector", "Isaiah", "Jerome", "Kingsley", "Lamont", "Marcus", "Nathaniel", "Octave", "Percy", "Rafe", "Silas", "Tobias", "Winston", "Adelaide", "Beatrice", "Celeste", "Dorcas", "Esme", "Fleur", "Genevieve", "Hattie", "Imani", "Jolie", "Keisha", "Lucille", "Mavis", "Nadine", "Odette", "Pearl", "Rosalind", "Selene", "Tamsin", "Zora"}),
        Map.entry("saltmarsh", new String[]{"An", "Binh", "Cuong", "Duc", "Hai", "Hung", "Khoa", "Long", "Minh", "Nam", "Phuc", "Quan", "Son", "Thanh", "Tuan", "Vinh", "Arief", "Budi", "Dewi", "Joko", "Somchai", "Anong", "Chai", "Lan", "Linh", "Mai", "Hoa", "Huong", "Kim", "Lien", "Ngoc", "Thao", "Thuy", "Trang", "Yen", "Siti", "Putri", "Maya", "Dara", "Noi", "Malee", "Sunan"}),
        Map.entry("tarnfell", new String[]{"Albrecht", "Andreas", "Beat", "Dominik", "Emil", "Felix", "Gian", "Hans", "Jakob", "Kaspar", "Lukas", "Matthias", "Niklaus", "Urs", "Reto", "Samuel", "Stefan", "Thomas", "Walter", "Xaver", "Anna", "Barbara", "Christa", "Elsbeth", "Franziska", "Gertrud", "Heidi", "Ines", "Johanna", "Karin", "Lisbeth", "Margrit", "Nina", "Regula", "Silvia", "Trudi", "Ursula", "Vreni", "Greta", "Mirjam"}),
        Map.entry("kaldera", new String[]{"Haruto", "Hiroshi", "Kenji", "Kazuo", "Masaru", "Naoki", "Ryo", "Satoshi", "Takeshi", "Yuji", "Minho", "Jinwoo", "Sungmin", "Taehyun", "Joon", "Hyun", "Daichi", "Eiji", "Goro", "Isamu", "Akiko", "Chiyo", "Emi", "Haruka", "Keiko", "Kimi", "Mariko", "Naomi", "Rina", "Sachiko", "Yoko", "Yumi", "Minji", "Soyeon", "Eunji", "Hana", "Jiyeon", "Sora", "Aiko", "Midori"}),
        Map.entry("sunreach", new String[]{"Bobby", "Calvin", "Dale", "Earl", "Frank", "Gary", "Harold", "Jim", "Keith", "Larry", "Mike", "Ned", "Pete", "Ray", "Steve", "Tom", "Walt", "Wayne", "Carlos", "Hector", "Darnell", "Marcus", "Kenji", "Betty", "Carol", "Dorothy", "Ellen", "Gloria", "Helen", "Janet", "Karen", "Linda", "Marge", "Nancy", "Pat", "Rita", "Sue", "Tanya", "Vicky", "Wanda", "Rosa", "Denise", "Lupe"}),
        Map.entry("dust", new String[]{"Ahmad", "Bashir", "Daoud", "Farid", "Hamid", "Idris", "Jamal", "Karim", "Latif", "Malik", "Nabil", "Omar", "Rashid", "Samir", "Tariq", "Walid", "Yusuf", "Zaid", "Rustam", "Timur", "Bahram", "Davud", "Aisha", "Dalia", "Farah", "Fatima", "Hanan", "Jamila", "Khadija", "Layla", "Mariam", "Nadia", "Noor", "Rana", "Salma", "Samira", "Soraya", "Yasmin", "Zahra", "Leyla", "Gulnara"}),
        Map.entry("spawn", new String[]{"Alex", "Ben", "Chris", "Dana", "Eli", "Frankie", "Gabe", "Hollis", "Ian", "Jordan", "Kai", "Lee", "Morgan", "Noel", "Owen", "Parker", "Quinn", "Riley", "Sam", "Taylor", "Uma", "Val", "Wynn", "Yael", "Mara", "Joss", "Ilya", "Tamsin", "Orrin", "Delia", "Emmett", "Farah", "Hana", "Juno", "Kasper", "Lena", "Milo"}));
    static final Map<String, String[]> LAST = Map.ofEntries(
        Map.entry("tarnfell", new String[]{"Keller", "Meier", "Schmid", "Brunner", "Steiner", "Baumann", "Gerber", "Frei", "Huber", "Zimmermann", "Moser", "Weber", "Fischer", "Roth", "Graf", "Hofer", "Berger", "Lang", "Bieri", "Imhof", "Gysin", "Looser", "Egger", "Kunz", "Amstutz", "Zurbriggen"}),
        Map.entry("kaldera", new String[]{"Tanaka", "Sato", "Suzuki", "Takahashi", "Watanabe", "Ito", "Yamamoto", "Nakamura", "Kobayashi", "Kato", "Kim", "Lee", "Park", "Choi", "Jung", "Kang", "Cho", "Yoon", "Shin", "Han", "Seo", "Hayashi", "Mori", "Ishikawa", "Ogawa", "Fujita"}),
        Map.entry("sunreach", new String[]{"Miller", "Davis", "Wilson", "Anderson", "Taylor", "Thomas", "Moore", "Jackson", "Martin", "Lee", "Thompson", "White", "Harris", "Clark", "Lewis", "Walker", "Hall", "Allen", "Young", "King", "Wright", "Scott", "Green", "Baker", "Adams", "Nelson", "Hill", "Carter", "Mitchell", "Garcia", "Rodriguez", "Washington", "Nakamura", "Kowalski", "O'Brien", "Sullivan", "Johnson"}),
        Map.entry("dust", new String[]{"Al-Rashid", "Haddad", "Nasser", "Khalil", "Mansour", "Sayeed", "Farouk", "Barakat", "Hakim", "Zaman", "Rahimi", "Karimov", "Aliyev", "Qadir", "Tahir", "Salim", "Darwish", "Jaber", "Naji", "Habib", "Azizi", "Amiri", "Bakr", "Qureshi", "Yilmaz", "Demir"}),
        Map.entry("spawn", new String[]{"Ashby", "Castell", "Doyle", "Gale", "Hallett", "Marsh", "Quill", "Reyes", "Rook", "Soto", "Tamm", "Weller", "Ng", "Ferro", "Kovac", "Voss", "Brandt", "Okafor", "Lindqvist", "Petrov", "Martin", "Silva", "Novak", "Cohen"}));

    /** Full name for a person of this nation (null/unknown = mixed). */
    public static String full(String nation, Random r) {
        String reg = People.regionOfNation(nation);
        String[] f = FIRST.getOrDefault(reg, FIRST.get("spawn"));
        String[] l = LAST.get(reg);
        if (l == null) { var n = net.indcomplex.factions.Nation.get(reg); l = n != null ? n.names() : LAST.get("spawn"); }
        return f[r.nextInt(f.length)] + " " + l[r.nextInt(l.length)];
    }
}
