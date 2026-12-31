# mnkh — Mongolian (khalkha), stage 2

Experimental. The chassis is `lang/itit` copied and renamed. It speaks, and
two of its phonemes are the language's own.

## The number it is

Family twelve, `0x0C0000`. IBM used one to five and eight;
`src/eci/lang/eci_romanizer.c` refuses families 6, 10, 11 and 16 without a
romanizer; 6 and 10 are Mandarin and Korean, 7, 9 and 17 are `ptbr`, `fifi`
and `plpl`. Twelve is clear of all of it. The settings section is `[12.0]`,
the library is `Static Engine MON`, and the module's own file name is
`ecimnkh.syn`.

## How the letters get in

`mnkh.codepoints` is the whole of the Mongolian here: each Cyrillic code point
arrives as the byte of a Latin letter, and `lang/mnkh/letters` — written for
this module — says what each of those letters sounds like. No alphabet of its
own, no new codes, no dispatch.

    а a  б b  в v  г g  д d  е e  ё o  ж j  з z  и i  й i  к k  л l  м m
    н n  о o  п p  р r  с s  т t  у u  ү u  ф f  х x  ц z  ч c  ш s  щ s
    ъ h  ы i  ь h  э e  ю u  я a  ө y

ъ and ь say `h`, which is silent in Italian, so they say nothing. Capitals
arrive as their lowercase. `х` and `ө` take the two Latin letters no other
Cyrillic letter needs (`x` and `y`) so that each can say a phoneme of its own.

## The two phonemes of its own

Declared in the phone statement, in the settings, and asked for by name from
the letters. `i_intfac.dr` was not touched: the engine reads the phonemes out
of the settings at startup, and a letter asks for one by name, so no
`registerPhoneme` call is needed for it to sound.

- **`h`, /x/**: consonant, voiceless, fricative, velar —
  `[2,1,1,1,3,3,3,1]` in the record. Its settings line copies k's numbers (the
  velar locus) with the seventh of the eight longs, the frication, set to 150
  as it is in s and z.
- **`8`, /ɵ/** (SAMPA's name for it): vowel, mid, central —
  `[1,0,0,8,5,1,1,0]`. Its numbers start from о and u and take the fourth long
  to 110, between о's 130 and u's 90.

Measured: `Монгол хэл` is `mon gcl hel`, `хамт` is `hamt`, `өвөр` is `8.v8r`.

## What the vowels say

`lang/mnkh/letters` gives the 26 Latin letters the Mongolian sound:
о says `c`, the open ɔ, and у says `o`, the closer vowel, which is the nearest
this module has to ʊ. Vowel harmony is not implemented: the vowels are read as
written, which is right for correctly spelled text and wrong for anything that
would need the suffix to be chosen by the stem.

## What stage 3 wants

1. Vowel harmony: [±ATR] with и neutral, and rounding among the non-high
   vowels. It needs a rule that scans back to the last vowel of the word, which
   the `letters` notation cannot express; `lang/plpl/rules/it_phone.up` and its
   `letters_plpl_*_follows` helpers are the model, since they walk the scan.
2. Reduction of the short vowels of non-initial syllables.
3. The digraphs ай, ой, уй.
4. A lexicon of its own; the sets are still Italian's.

## Stress: first syllable (hand patch on it_strss.dr)

Italian stresses the penultimate; khalkha stresses the first syllable of the word.
`assign_ital_stress` (lang/mnkh/rules/it_strss.dr, label L4) was patched so the
walk stops after one advance instead of running to the penultimate: it saves 872
on the first token, advances once, then jumps straight to L5/L6, which saves 864
and calls assign_primary_stress(872, 864).

Backup of the untouched rule: /tmp/it_strss.dr.bak (scratch, not durable).
To revert: restore the backup, rm lang/mnkh/delta_rules_mnkh.c build/libevv-mnkh.a,
make LANGS="lang/mnkh" probe.

Written as an it_strss.up instead, this failed twice, and the reason is worth
keeping: `assign_primary_stress` takes two state offsets (872, 864) that the
walk fills. A .up that calls it without the walk compiles and then produces
0 samples -- the engine stays silent rather than stressing the wrong syllable.
The .up also needs `through wrappers` / `afresh` (a `bare` rule has no frame and
no prologue) and internal calls must be written with their ZZ prefix
(`call ZZfence_null`, not `call fence_null`).

## The third phoneme of its own: q, /ɣ/

Mongolian's г is a voiced velar fricative, not a stop, except at the start of a
word. Added as `q`, code 113 (a byte no other phoneme claimed):

- `mnkh.statements`, `statement phone`: value `q` after `8`, record
  `02 02 01 01 03 03 03 01` -- /x/'s record with the voicing byte at 2, which is
  b's and g's. Order in that list is declaration order, so appending is right.
- `mnkh.settings`: g's line (velar locus, 128 75 130 130) with the frication
  field at 150, as s and h have it. Phoneme lines renumbered to 37.
- `rules/constants`: `bytes say_25 71`, then `tools/rules/consts.py mnkh`.
  Without that constant the build stops: it_phone.obj names say_25 and the
  module cannot say where it is. Any new phoneme needs its say_NN.
- `letters`, block `g`:

      letter g
        g at start  says g
        g  says q

  Word-initial keeps the stop; everywhere else is the fricative. Not
  "between vowels": in Монгол the г follows н, so an intervocalic condition
  would miss the very word this was for.

## Vowel harmony: the plan, and why it fits the letters notation

Khalkha harmony is two dimensions: [±ATR] (back/front), and rounding among the
non-high vowels. и is neutral and passes the class of whatever precedes it.

The class is set by the first vowel of the word and every later vowel agrees
with it, so a rule that reads *the vowel to the left* propagates the class
correctly through the word without ever needing to scan back to the start --
which the letters notation cannot do anyway. The first vowel has nothing to
its left, keeps its written value, and that is the class the rest follow.

So the shape is a class per harmony set and one arm per affected letter:

    back means а о у
    front means э ө ү е
    neutral means и

    letter a
      a after front  says <ae>
      a  says a

Letters that need it (written form -> harmonic realisation):

    а  [a] / [æ]      о  [ɔ] / [ɵ]      у  [ʊ] / [ʏ]
    э  [e] (front only)                ө  [ɵ] (front only)
    и  [i] everywhere, neutral

New phonemes this needs, each with its own code, settings line and `say_NN`
constant (see the /ɣ/ recipe above): `ae` [æ] and `Y` [ʏ]; [ɵ] already exists as
`8`, and о in a front word can use it.

Open question to settle before writing it: whether [ʊ]/[ʏ] should differ from
the current у, which says `o` (the closer vowel) because the module has no ʊ.

Then non-initial vowel reduction: the short vowels of non-first syllables
centralise toward [ə] in fast speech. That wants a phoneme for [ə] and an arm
per vowel testing "not the first vowel of the word", which needs
`where the word passes <rule>` rather than a neighbour test.

## Reading what the engine decided

    build/probe-mnkh "<word>" /tmp/x.wav p

The third argument `p` makes it print `speak: phonemes `[...]`` -- the phone
string, with the stress marks. This is the only honest check there is; a WAV
that differs in bytes is not evidence of a change in sound.

What it said, with the module as it stands:

    ма         [.1ma]          мэ   [.1me]     мо  [.1mc]    му  [.1mo]
    үг         [.1oq]          хүн  [.1hon]
    Монгол     [.0mon.0qol]    баярлалаа  [.0ba.0ar.0la.0la.0a]

Two defects that this shows and nothing else did:

1. **No primary stress in a word of more than one syllable.** A monosyllable
   carries `.1`; a longer word carries `.0` on every syllable. The patch to
   `assign_ital_stress` (label L4) removed the primary instead of moving it:
   the walk now stops early and `assign_primary_stress` is called with points
   that do not make a piece, so the rule never reaches `succeed` with a marked
   token. The penultimate version at least marked one. Fix this before anything
   else that is audible.
2. **`ү` still says `o`.** Its own letter (`q`) and its own phoneme (`ue`,
   [ʏ]) exist, and the alphabet record now names it, but the byte `q` renders
   as `k` (`үг` came out `[.1ko]`, `хүн` `[.1iks]`), so the codepoints line
   is back to `ү -> u`. Something before the alphabet decides that byte: it is
   not the letter rule and not the alphabet record. Find it before trying again.

## Two traps worth remembering

- `mnkh.codepoints` is text, but `delta_codepoints_mnkh.c` is generated and is
  not rebuilt on its own: run `tools/module/codepoints.py mnkh` after editing
  the text, or the change never arrives.
- `letters` silently accepts a second block for the same letter, and the first
  one wins. A stale `letter q / q says k` sat above the new block and made the
  new one dead. Check for duplicate blocks after any edit; `letters.py write`
  reports nothing about it.

Also: the phoneme names an alphabet record may use are the `value` lines of
`field phon_form` in `mnkh.statements`, which stopped at `#` -- `h`, `8`, `q`
and `ue` had to be appended there before `alphabet.py set` would accept them.

## The free-byte route for ү is a dead end

The accent bytes 0xE1-0xF1 look free (`alphabet.py show mnkh e2` says so) and are
not: they are Latin-1's accented letters, and the alphabet already knows them as
the base letter plus an accent flag. 0xE2 is `â`, whose code is 117, which is
`u`. So pointing `ү` at one of them gives it `u`'s record and `u`'s phoneme
(`үг` came out `[.1aq]`, falling through to `a`), and `alphabet.py set` on such
a byte rewrites the record of the base letter instead of making a new one --
setting `e2` to `ue` changed the phoneme of code 117.

A byte of its own means a character the alphabet does not already know, which
means creating one rather than reusing a slot. Until then `ү -> u` in
`mnkh.codepoints` and `ү` sounds like `у`.

## What a `where the word passes` rule must compare against

Not the byte in the text, and not the phone. The **character code the alphabet
gives the letter**. `tools/rules/letters.py` builds every letter test as
`known.name("lts", bytes([lcode[m]]), m)` -- one byte, and it is `lcode[m]`.
For this module, from `tools/module/alphabet.py show mnkh a e o u y q`:

    a = 1   e = 2   o = 4   u = 5   q = 23   y = 30

With those in the `fr_*` constants, `mnkh_first_vowel_front` discriminates:
`эла` fires the front arm, `ала` stays back. ASCII, the Cyrillic UTF-8 bytes and
the phone codes all fail silently -- every test misses and the rule always
answers "back", which looks exactly like a rule that is never called.

## Still open: the `ae` phoneme does not sound

Firing the arm makes `эла` come out `[.1el<garbage>]`: the phoneme is inserted
but produces junk. It has its settings line (fourteen numbers, `a`'s with the
backness axis at 140 instead of 200) and its record in the phone statement, and
it still does not sound. `tools/module/phonemes.py` says a phoneme sounds
through a rule `<x>_ph_<name>` that sets the source and calls a locus rule;
`h` and `8` happen to work without one, `ae` does not. Give it a `ph` rule
before wiring the harmony arms back in.

## Harmony, state of play

Working: the rule and the arms. `letters` has

    letter a
      a  says E where the word passes mnkh_first_vowel_front
      a  says a

so `a` in a word whose first vowel is front says `E`, the open front vowel the
module already has from Italian. `эла` is `[.1e.0le]`, `ала` is `[.1a.0la]`.

Two things are unfinished:

- The rule in `lang/mnkh/rules/mnkh_harm.up` is the **no-loop** version: it
  reads the first character only, so a word that begins with a consonant
  (`гэла`) answers "back" and gets no harmony. The version with the
  `advance_tok` loop is saved at `/tmp/harm_full.up` and is the one to put
  back; the `fr_*` constants are already the right values.
- `ae` ([æ]) is declared, has its settings line, and renders as junk when a
  letter asks for it. Until it has whatever rule `h` and `8` got away without,
  `E` stands in for it.

## Harmony: working, with the loop

`mnkh_first_vowel_front` now carries the `advance_tok` loop and walks past the
consonants to the first vowel. Measured:

    гэла [.1ge.0le]   гала [.1ga.0la]
    гэло [.1ge.0l8]   гало [.1ga.0lo]

`letters` carries two arms:

    letter a
      a  says E where the word passes mnkh_first_vowel_front
      a  says a
    letter o
      o  says 8 where the word passes mnkh_first_vowel_front
      o  says c

`E` is Italian's open front vowel standing in for [æ], and `8` is the module's
own [ɵ]. Still to do: `u` in a front word (it needs `ue`, which does not sound
yet), and `ae` itself.

## The ү is blocked by the code space, not by the rules

Three ways in, all closed:

- `ү -> q` (0x71): the letter `q` reads as `k`, and `сүү` comes out silent.
- `ү -> 0xa5` with the phoneme `ue` moved there: `үг` expands to junk
  (`[.1sim.0bo.0lo]`), `сүү` silent.
- a byte of its own in the accent range: those are Latin-1 aliases of existing
  letters, not free slots.

The reason is that the free bytes are gone. There are 24 codepoints targets and
39 phoneme codes; every lowercase byte is one or the other, and every free
uppercase byte renders as junk (that is what killed `ae` at 88 = `X`). So `ү`
keeps `u` and sounds like `у` until either a phoneme code is freed or a way is
found to make an uppercase code sound.

## Where the harmony stands

`a` and `o` follow the word's class through `mnkh_first_vowel_front`. `u` does
not, because it needs `ue`. Reduction of non-initial vowels is not started: the
letters notation cannot say "not the first vowel", only "not the first letter",
and that would reduce the stressed vowel too. It wants a rule over the phone
string called from `it_symb.dr`, next to `assign_ital_stress`.

## Two sources of `say_*` constants, and the second wins

`rules/constants` (mine) and `rules/constants.letters` (written by
`tools/rules/letters.py`) both define `say_26`, `say_27`. The generated one
wins, and it derives the phone code from the phoneme's **position in the
`statement phone` value list**, not from the byte in its `Phoneme` line:
`ae` is 38 (0x26) and `ue` is 39 (0x27). Mine were shadowed and are gone; do
not add `say_*` by hand for a phoneme the letters name.

## Why the ү cannot get a sound of its own

It needs a *character* to travel on, and there is none left: all 26 lowercase
Latin letters are already the target of some Cyrillic letter and already have a
generated rule; uppercase letters and punctuation have no rule and
`letters.py` will not invent one ("it_phone.dr has no rule called
apply_ital_L_rules to stand in for"). Freeing an Italian phoneme's code does
not help, because the missing piece is the character, not the code.

Left open: `ү -> q` inserts `say_27` (ue) and the engine still says `k`.

## The Cyrillic mapping, and why a character cannot be lent

Every Latin character the codepoints use is shared by a Cyrillic case pair, and
three of them by two letters:

    щ → s (with ш)     ё → o (with о)     ъ → h (with ь, silent)     ү → u (with у)

Measured: `щё [.1sc]`, `ёж [.1cJ]`, `объём [.1c.0bom]`. So lending щ's or ё's
character to `ue` would take ш's or о's sound with it.

`q` (0x71) is the one character only `ү` uses, and it still answers `k` with the
alphabet record set to `ue` and with a `letter q says ue` rule, and with
neither. Something before the alphabet owns that byte. That is the thing to
understand before the ү can be fixed; it is not a shortage of codes.

## ү by way of the harmony: works where there is another vowel

`letter u` now carries

    letter u
      u  says ue where the word passes mnkh_first_vowel_front
      u  says o

so `ү` -- which arrives as the same character as `у` -- becomes [ʏ] in a word of
the front class:

    хэлүү [.0he.1lue.0ue]   гэрүү [.0ge.1rue.0ue]   өгүүл [.08.0que.1uel]
    баруун [.0ba.0ro.1on]  (back class, у stays o)

It cannot help `үг`, `хүн`, `сүү`: there the ү is the only vowel, and since it
arrives as `u` there is nothing in the word to tell it from `у`. Classifying
`u` as front would front `уул` and `сум`; classifying it as back leaves `хүн`
behind. The harmony needs a second vowel to read the class from.

## Why ү cannot have a character of its own: the character must be a vowel

Tried, measured, closed:

    ү -> 9 (digit) + alphabet says ue        үг [.1nc.0ve]      сүү silent
    ү -> 9, no letter rule                   үг [.0dop.1pi.0a]  сүү silent
    ү -> w (free letter, `w says ue`)        үг [.0dop.1pi.0a]  сүү silent

and what does work is `ү` on `u`, with the harmony inserting `ue` from a vowel
letter (`хэлүү [.0he.1lue.0ue]`).

The difference is the character's class in the alphabet, not whether it has a
rule: `w` is a glide and `9` a digit, and a vowel phoneme inserted from a
non-vowel character builds junk. So the character must be a **free vowel**, and
the five vowel characters (a, e, i, o, u) are all taken by Cyrillic letters
Mongolian uses. `q` and `w` are the only free letters and neither is a vowel.

Conclusion: ү keeps `u` and takes [ʏ] only where another vowel settles the word's
class. Anything else costs a vowel that Mongolian needs in every word.

## Digits are numbers, and the numbers are Italian

    probe 8     -> "otto"                [.1ct.0to]
    probe 9     -> "nove"                [.1nc.0ve]
    probe 100   -> "cento"               [.0o.1en.0t8]
    probe 2026  -> "duemilaventisei"     [.0do.0e.1mi.0la]

The number reader runs before the letter rules, so a digit can never carry a
phoneme. It also means a number in Mongolian text is read aloud in Italian --
this module inherits Italian's number rules whole, and that is more audible than
anything left in the ү.

And `ө` is not on a digit: `ө -> 0x79` (the letter `y`), and `letter y says 8`
is what asks for the phoneme named `8`. The digit was only ever a name.

So the ү needs a free **vowel letter**, and all five are taken. `q` answers `k`;
`w` builds junk as con, as glide, and with its record saying `ue`.

## Numbers are Italian, and they are compiled bytecode

`it_numbr.dr` (26 rules) and `ut_numbr.dr` (9) come from IBM's objects and build
each number word as phones inside the bytecode; the words are in no list in the
module. Measured: `1 [.1u.0no]`, `2 [.1do.0e]`, `11 [.0on.1di.0o.0i]`,
`21 [.0ven.1tue.0n8]`, `1000 [.1mil.0le]`, `2026 [.0do.0e.1mi.0la]`.

Rewriting those 35 rules for Mongolian is a large job. The proportionate route
is a pre-pass that turns digit strings into Mongolian words before the engine
sees them, in the app where the text is prepared: нэг, хоёр, гурав, дөрөв, тав,
зургаа, долоо, найм, ес, арав, then арав/хорь/гуч/дөч/тавь/жар/дал/ная/ер,
зуу, мянга, joined as Mongolian writes them (арван нэг, хорин хоёр).

## Numbers: the pre-pass in the app

The module reads numbers in Italian (`2026` is "duemilaventisei") because it
inherits Italian's number rules, which are 35 rules of compiled bytecode that
build the words out of phones. Rewriting those is not worth the risk, so the
digits are turned into Mongolian words before the engine sees them:

- `app/src/main/kotlin/com/angelonmx/reloquence/MongolianNumbers.kt`
- `Eci.kt`, `encode()`: MONGOLIAN goes through `expand()` before encoding.

    нэг, найм, арван нэг, хорин нэг, зуу, хоёр мянга хорин зургаа
    зуун тав (105), хоёр зуу (200), мянга тав (1005), гучин тав, ерэн ес

Not compiled here (no Android SDK, Java 11); the algorithm was checked in
Python and the words were synthesised with the probe.

## Replacing the number reader inside the module: why it is a separate job

`it_numbr.dr` (26 rules, 9174 lines) and `ut_numbr.dr` (9 rules, 2282 lines)
are the whole Italian number reader with its morphology: teens, doubles,
hundreds, thousands, millions, billions, ordinals, dates, times, money,
fractions, Roman numerals, gender agreement, final-vowel elision. The words are
not a list: they are built inside the bytecode from an index table
(`mnkh_evv_glob_data_3`, 545 bytes of indices) and inserted as phones with
`insert_2pt_s` (99 calls).

Mongolian does not share that skeleton -- no gender, no elision, tens change
shape before a unit (арав / арван), hundreds and thousands take -н, compounds
are written joined -- so this cannot be a substitution of words. It would be a
new reader written from scratch, in the same shape as `mnkh_harm.up`, and
hooked where the IBM one is called today: a job of days, not of one sitting.

Until then the app's pre-pass (`MongolianNumbers.kt`) does the work.

## The number words CAN be replaced: Polish already did it

`lang/plpl/rules/it_numbr.up` (553 lines, 29 rules) is the model. Its own header
says it: Italian's structure stays -- which arm fires for which digit, how the
digits group into hundreds and thousands -- and only the **words** are replaced.
Each arm calls a wrapper whose name carries the word and its length, so a Polish
word is one of our wrappers plus one call name changed in the arm.

    rule pol_say_2 takes 3 from glob.obj
      bare
      raw push param 2
      ...
      raw push sym pol_num_2
      raw push imm 3                  # the length, in characters
      raw call insert_2pt_s arity 5 depth 8

    bytes pol_num_2   0d 1c 01        # dwa -- 0d 1c 01 are d, w, a's alphabet codes

The word is inserted as **characters**, so the letter rules already written
pronounce it. The call site is renamed in the decompiled base: `plpl/rules/
it_numbr.dr:2762` says `call pol_say_2` where the Italian one was.

No other module has this: dede, eses, esus, frca, frfr, enus, engb carry only
their IBM `*_numbr.dr` (enus has a 7351-line `.up`, which is the decompiled text
written out, not a rewrite), and jajp, kokr and zhcn have no number rules at all.

For Mongolian the open problem is the one Italian does not have: the tens change
shape before a unit (арав / арван, хорь / хорин) and hundreds and thousands take
-н. That wants a second wrapper chosen by whether a unit follows.

## The number words, replaced the way Polish did it

`lang/mnkh/rules/it_numbr.up` holds one wrapper per word, written in `raw` so
that nothing about it can differ from IBM's but the symbol and the length:

    rule mn_say_2 takes 3 from glob.obj
      bare
      raw push param 2
      raw push param 1
      raw push param 0
      raw call lpta_rpta_loadp arity 3 depth 3
      raw push imm 0
      raw push sym mn_num_2
      raw push imm 4              # the length, in characters
      raw push imm 1
      raw push param 0
      raw call insert_2pt_s arity 5 depth 8
      ...

and the word is characters of the alphabet, not phones, in `rules/constants`:

    bytes mn_num_2   1d 04 04 18   # хоёр -- x, o, o, r
    bytes mn_num_3   0f 05 18 01 1b
    bytes mn_num_4   0d 1e 18 1e 1b
    bytes mn_num_5   1a 01 1b
    bytes mn_num_6   1f 05 18 0f 01 01
    bytes mn_num_7   0d 04 13 04 04
    bytes mn_num_8   15 01 03 14
    bytes mn_num_9   02 19
    bytes mn_num_0   1a 02 0f

The arms in `it_numbr.dr` were renamed from `ZZlprp_load__insert_2pt_s_1_<len>_
ZZstring<NN>` to `mn_say_N` (eight arms, `ZZstring133` and `ZZstring168` appear
twice each). Measured: 2 хоёр, 3 гурав, 4 дөрөв, 5 тав, 6 зургаа, 7 долоо,
8 найм, 9 ес, and 2026 is already `хоёр` + "mila".

Still Italian: 0 ("zero" -- ZZstring152 is not the string that produces it),
1 (silent, and it was silent before any of this), 10, 11, 21, 100, 1000.
A copy of the module before this work is at /tmp/mnkh-good.

## The zero is not a number rule: it is `ital_char_name`

`ia_text.dr`, rule `ital_char_name`, names each character. For `0` its jump
table lands on

    label L4 was $X1$91375
      load movl sym ZZstring152 into r7      # "zero"
      jump to L173
    label L173 was at_0xbf1
      load movl reg r3 into r2               # the length, from a table

so renaming the two `ZZstring152` call sites in `it_numbr.dr` changed nothing.
To make it тэг: point that `sym` at `mn_num_0` and square the length, which in
that arm comes from `load movl imm 260 into r3` (a table, not a bare number) --
with the length left at 4 and a three-character word it would eat a character
too many.

The one is silent, and was silent before any of this work.

## The one and the zero

**One.** `insert_ital_number_one` is called from exactly two places --
`it_numbr.dr` and `ia_text.dr` (the `ital_char_name` arm). Both now call
`mn_say_1`, which inserts нэг, and `1` speaks. Before that it was silent, in
Italian, before any of this work.

**Zero.** The arm is in `ia_text.dr`, rule `ital_char_name`:

    load movl imm 260 into r3            ->  load movl imm 259 into r3
    load movl sym ZZstring152 into r7    ->  load movl sym mn_num_0 into r7

The immediate is not a bare number: its low byte is the length. 260 is four
characters ("zero"), 259 is three ("тэг"). Changing only the word would have
eaten a character too many.

Measured: `0 [.1teq]`, `1 [.1neq]`, and `01` says only тэг -- a leading zero is
not read aloud anyway, noted and left.

## Ten, and why the tens need more than a word swap

Ten is done the same way as the digits, with one trap: in the teens rule the
insert helper carries the length in its own name, `ZZlprp_load__insert_2pt_s_1_5`
for "dieci". Changing the symbol to `mn_num_10a` (арав) meant changing the
helper to `_1_4` as well. Measured: `10 [.0a.1rav]`.

The tens are not the same job. Replacing "venti" with `mn_tens_20` ("хорин " with
a trailing space, six characters, helper `_1_6`) gave

    20 [.0ho.1rin]            right
    21 [.0ho.0ri.1no.0no]     broken -- the unit came out "ono"
    25 [.0ho.1rin]            the unit is swallowed

because for 21 and up the unit is not inserted by that arm: Italian's elision
path puts it inside the word ("ventuno"), and a longer arm makes it append its
own ending. Mongolian has two forms of each ten -- хорь alone, хорин before a
unit -- and the Italian reader has one. The fix has to find where the arm knows
whether a unit follows, and pick the form there. Reverted until then.

State: 0 тэг, 1 нэг, 2-9, 10 арав in Mongolian; 20 and up still Italian.

## The tens, and the branch that knows whether a unit follows

`convert_ital_double` does three things per ten: insert the word, test whether
what follows is a unit (`test_string_s` against `ZZstring182` = "uno"), and if
it is, call `delete_stem_final_vowel` and insert the unit. That test is the
place the arm knows -- the elision is the part that does not suit Mongolian.
Replaced with `mn_keep_stem`, a rule of the same shape that deletes nothing, so
"хорин" + "нэг" stays хорин нэг and "хорин" + "тав" gives хорин тав.

Measured: 20 хорин, 21 хорин нэг, 25 хорин тав, 30 гучин, 35 гучин тав,
90 ерэн. Still Italian: 40, 50, 60, 70, 80 (their arms insert differently),
100, 1000. And 20 alone should be хорь: that is the same test, read the other
way round.

## ч was saying the open o

`letter c` said `c`, and `c` in this module is the phoneme of the open ɔ -- a
name inherited from Italian where `c` is that vowel. So ч came out as a vowel,
and гучин was "гуоин". Fixed to `C`, Italian's [tʃ]. That was wrong in every
word with ч, not just in numbers.

## Teens

Each Italian teen is its own word, so each arm carries one. Replaced with
"арван" + the unit, and hit a limit worth remembering: **the insert helpers
exist only for certain lengths** -- 1 to 8, then 10 and 11. There is no `_1_9`
and no `_1_12`, so "арван нэг" is written `арваннэг` (8) and "арван зургаа" is
`арванзургаа` (11), while the rest keep their space.

Done: 11, 12, 13, 16, 17, 19. Missing: 14, 15, 18 -- their Italian words do not
appear in the data table under the spellings searched (quattordici, quindici,
diciotto).

Measured: 21 хорин нэг, 22 хорин хоёр, 25 хорин тав, 30 гучин, 31 гучин нэг,
100 зуу. 200 is "хоёр cento", 150 comes out mixed, 1000 is still "mille".

## The tens 40 to 80, and how each arm got its own length

The arms for 40, 60 and 70 jumped to a shared label that inserts with a fixed
length. Instead of touching the shared one, each arm now carries its own copy of
the insert sequence with the length of its own word. 50 already inserted inline,
so only its `push imm 9` became `push imm 5`. 80 shares a label whose length is
4, which is what наян needs, so only the word changed.

Done: 40 дөчин, 45 дөчин тав, 50 тавин, 60 жаран, 70 далан, 80 наян, 90 ерэн,
100 зуу, 1000 мянга, 14 арван дөрөв.

Still Italian: 15 and 18 (their words are not in the data table under any
spelling tried), the "mila" of 2000 and 2026 (a different string from "mille"),
200 and the compound hundreds, and 20 alone should be хорь.

## 15 and 18, and where the multiplier stops (31 Dec)

15 and 18 are in: `mn_t_15` (арвантав, 8 bytes) and `mn_t_18` (арван найм, 10)
are placed in their arms of `it_numbr.dr`, and both speak: 15 = 6787 samples,
18 = 8030. The teen arms for 12, 13, 14, 17 and 19 split the word in two
(`арван` + the unit); 15, 16 and 18 are single words in the data, so they keep
their own insert. 11 and 16 already worked the same way.

**The "mila" of 2000 and 2026 is a wall.** `it_numbr.dr:6925` inserts the
multiplier with `push sym string_89` and `call ZZinsert_l_1_5` (two arguments,
left insert). Swapping in a five-byte мянга (`mn_thousand_m`) silences the whole
number: 2000 and 2026 come out with no phonemes at all, with `_1_5` and with
`_1_6`. The four-byte "mila" works, so that helper takes four characters and no
more. The thousand itself (`it_numbr.dr:6824`) uses a different call,
`ZZlprp_load__insert_2pt_s_1_5`, which takes four arguments and two slot
addresses (slotaddr 100 and slotaddr 88) and accepts the same five bytes. Doing
that at 6925 means reconstructing the second point for that rule, and a wrong
guess there is silent, so it was left alone.

**"cento" is not reachable from the rules text.** 200 speaks "хоёр cento" and
300 "гурав cento". Patching `ia_gcat.dr:593` (`string_81` to `mn_hundred`) and
`ia_gcat.dr:624` (`string_87` to `mn_thousand`), then rebuilding, changes
nothing at all: 200 stays "хоёр cento", 2000 stays "хоёр mila". Those lines are
the recognition side, not the speech side. The word that is spoken comes from
the builtin Italian data, which is not in the `.dr` text, and the string index
for "cento" in the speech path has not been found. Both patches were reverted.

**20 alone** is still хорин. 20 and 21 share one insert (`it_numbr.dr:3389`,
`push sym mn_tens_20`), and the branch that separates them in Italian is the
elision, `delete_stem_final_vowel`, which `mn_keep_stem` turns into a no-op.
хорь needs a test for "no unit follows" in that rule; not attempted.

Speaks: 0-19, 20-31, 40, 45, 50, 60, 70, 80, 90, 100, 1000.
Still Italian: 200, 150 (mixed: зуу тавин), the multiplier of 2000 and 2026.

## The two walls came down: where the Italian words actually live (31 Dec, later)

The word a rule inserts is not in the rules text at all. It is a store of bytes
in `lang/mnkh/mnkh.consts`, one `store` line per store and then the bytes thirty
two to a line; `tools/rules/consts.py write mnkh` turns that text back into
`delta_consts_mnkh.c`. `lang/mnkh/rules/symbols` says which store and how far in
each `string_NN` falls. That is where "cento" and "mila" are, and they can be
rewritten.

The shape of a stored word, read off the data: a `0xc7` marker byte, then one
code per character, then `00`. "cento" is `c7 0c 02 15 1a 04 00`; "mila" is
`c7 14 03 13 01 00`. The `0xc7` is required: a word written without it speaks
nothing at all (tested).

The `ZZinsert_l_1_N` family copies **N bytes** from the symbol, marker
included, so N is one more than the number of characters. Only certain N exist
(1 to 6, then 9, 10 and 11), which is the length limit from the teens section,
now explained. `ZZlprp_load__insert_2pt_s_1_N` takes the raw byte count instead
and also needs two slot addresses.

What was done, in the store `mnkh_evv_it_numbr_data_3`:

- `string_83` at 292, the "cento" of the compound hundreds: now `c7 1f 05 05 00`
  (зуу), and its call site inserts with `ZZinsert_l_1_4`.
- `string_89` at 308, the "mila" of the thousand multiplier: now
  `c7 14 1e 15 0f 01 00` (мянга), and its call site inserts with
  `ZZinsert_l_1_6`.

Measured: 200 хоёр зуу, 300 гурав зуу, 500 тав зуу, 1000 мянга, 2000 хоёр
мянга, 2001 хоёр мянга нэг, 2010 хоёр мянга арав, 2015 хоёр мянга арвантав,
2026 хоёр мянга хорин зургаа, 2500 хоёр мянга тав зуу. Nothing else moved.

Still wrong: 900 and 1900 say "ес зүү" and "мянга ес зүү" -- ес and ерэн are
front-vowel words and the harmony rule reads the first vowel of the joined word,
so зуу comes out зүү. 150 is зуу тавин where it should be зуун тавь. And 20
alone is still хорин: the short forms (хорь, гуч, дөч, тавь, жар, дал, ная, ер)
each need their own string and their own branch in `convert_ital_double`, since
dropping the final н is not the same as deleting a character.

## The bare hundred against the compound hundred: what the token test does (31 Dec, last)

The hundred arm inserts one word for 100 and for 101-199 alike (`it_numbr.dr`,
the arm that starts at label L5). Italian has "cento" in both cases, so the
original rule has no reason to tell them apart, and the two differ in Mongolian
(зуу alone, зуун before a unit).

The obvious signal is the token the rule is scanning: it tests that token
against `string_80` at the top of the rule (label L2) and against `ZZstring182`
at L5. `string_80` is the bytes `35 35 35 00` at offset 280 of
`mnkh_evv_it_numbr_data_3`, which reads as a run of three of one code.

Tried: at L5, test the scanned token against `string_80`; insert зуу when it
matches and зуун when it does not. Measured after that build: 100 kept зуун
(no match), 105, 110 and 150 kept зуун (no match), and 199 came out with зуу
plus a broken tail (match). So the scan is not sitting on the same thing for
100 and for 199, and that test does not separate "nothing follows" from "a unit
follows". Reverted: the arm inserts зуу again, and 100, 105, 150 and 199 are all
зуу.

What that means for whoever picks this up: the distinction has to be made
earlier in the rule, where the digits are still visible, not at the insert.
