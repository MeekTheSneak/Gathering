# Changelog

What each release changed, for players and server owners.

## 1.2.0

For Minecraft 26.3 and for Minecraft 1.21.1, on NeoForge and on Fabric: four jars, one mod. A server and
its players all need this version. Everything under 1.1.0 is in it.

**New**

- A jar for Minecraft 26.3 (NeoForge 26.3.0.119 or newer, or Fabric Loader 0.20.1 with Fabric API 0.170.0).
- One source builds all four. Run `choose-jar`, say which Minecraft and which loader, and the jar is in
  the `jars` folder.
- The collection searches as you type. It sorts by mana value, and marks the cards you want.
- A deck you closed half built is there when you open the same collection again. **Start over** empties it.
- The deck screen copies the decklist, to paste into a deck site or import on another server.
- A card's tooltip says what it costs, what it is, its size and its rarity.
- In a trade, names are in the color of their rarity, foils have a star and cards on your wants list are
  green. Hold Shift to put up every copy.
- A card's details can put it on your wants list, or take it off. Wanted cards are marked in drafts too.
- The cards you have drafted are laid out by color, then by cost.
- After looking through your own library, **Done and shuffle** does both.
- Two more pages in the guide: Collecting, and Trading.
- The mod's settings open from Options > Video Settings as well as from a table. Each says what it does,
  and a right-click steps back.
- A pack opened at once names the rares in it, and anything on your wants list.

**Balance**

- Most villages have a card shop now. The building was a block too deep for where houses go, so plains
  villages hardly ever had one and desert villages never did.
- A collector booster costs four Mana Coins, and an old starter or tournament deck three: about the rares
  each holds. A bundle's basic lands are free.
- A shopkeeper learns faster from the dearer trades, and one cured of being a zombie no longer sells a
  deck for a single coin.
- The shop's chest holds one or two packs and two or three coins.

**Fixed**

- **Shopkeepers take Mana Coins.** One hired while the shop still sold for emeralds went on asking for
  emeralds, for as long as the same things stood on the counter. All of them ask for coins now.
- A server that crashes can no longer copy cards or lose them. The player and the block or player they
  traded with are saved together.
- A modified game can no longer pull a chosen card out of the middle of its own library.
- With no internet connection, the mod gives up sooner and fills less of the log.
- On Fabric for 1.21.1, the shop window says Card Shop, and not `entity.minecraft.villager.shopkeeper`.

**Moving a world from 1.21.1 to 26.3**

- Tables, collections, display cases, decks, tournaments, replays and games in progress come along.
  Back the world up first; Minecraft asks.
- If you make a new installation for 26.3, copy the `config` folder over with the world. The games in
  progress are locked with `config/session.key`. Without it, a table with a game on it says it cannot
  open the game, and crouching and using it gives everybody their deck back.
- Create's Display Links and Deployers, and tables on Create Aeronautics ships, are in the NeoForge jar
  for 1.21.1 only. Neither mod is out for 26.3.

**For server owners**

- If `collection.sealed_price_item` in `config/gathering-server.toml` is `minecraft:emerald` because
  somebody set it so, it stays, and the log says so at the start. `gathering:mana_coin` is the default.
- New commands: `/gathering collection owner [player]` says whose a collection is, or gives it to
  somebody; `/gathering owed <player>` hands over what they are waiting for; `/gathering starter reset
  <player>` lets them have the two starter boosters again. `/gathering pack give` takes a player, and set
  codes complete with Tab.
- `collection.village_shop_weight` is 60 by default, and a file still at the old default of 20 follows it.
- The `casual` and `long_run` profiles are priced in Mana Coins.
- Less memory: the booster data of at most 32 sets is held at once.

## 1.1.0

For Minecraft 1.21.1, like 1.0.0. A server and its players all need this version.

**New**

- The collection screen scrolls. Turn the wheel, use a trackpad, or drag the bar at the side; Page
  Up, Page Down and the arrows still move a screenful.
- The table's log and the search for an action scroll, and so do long lists of choices, prizes and
  commander damage that used to run off the window.
- Packs can be torn open with Space or Enter, and sleeves can be picked with the keyboard.
- The tournament clock on screen counts down second by second, and the wheel turns the pages of
  its lists.
- Decklists are read in more of the ways they are written: a commander set apart by a blank line,
  "SB:" lines, "//Sideboard", headings such as "Instants (4)", and "# !Commander".

**Changed**

- Searching a collection follows Scryfall more closely. `id:rg` finds every card that may go in a
  red-green deck. `c<rg` and `c>rg` leave out red-green itself. `c:m`, `c=2`, `is:foil` and
  `m:2ww` work, accents need not be typed, and a word that is not a color finds nothing.
- A preconstructed deck or a box is sold whole or not at all. Many decks were missing the cards
  that came from another set. Some cost more now, because there is more in them. A few products
  are not sold any more: those with a random part, and a few cases too big to open at once. One
  you already have still opens.
- Everything a shop can sell comes round in its turn. Some of it never did.
- Newer commander pairings are allowed (Friends forever, Survivors and the others of their kind),
  and so are legendary Vehicles, and legendary Spacecraft with a power and toughness. A Limited
  deck may hold whatever was opened.
- A card that goes back to a hand or a library leaves its counters and notes behind.

**Fixed**

- Loaner decks can be borrowed again. Every one of them failed.
- A table mined by hand in survival drops itself.
- On Fabric, a villager takes the shopkeeper's job at a shop counter, and a trial chamber's vault
  pays one find rather than three or four. On NeoForge, a village at the world's spawn can have a
  card shop.
- Opening a pack of more than sixty-four cards no longer disconnects you.
- A finished draft hands out every pool, even when a drafter has gone home.
- A tournament survives a server restarted between two rounds, and a top eight that is missing a
  player cuts to a top four rather than ending the event.
- A table with a draft, a sign-up, a match or a pot on it can no longer be hidden by building
  another table against it.
- "1 Demonic Tutor" in a decklist is Demonic Tutor, and not a cheaper card with it on the back.
- Double-faced cards have the color and cost of their front face, so searches and filters find
  them.
- Coming back to a game after a restart or a lost connection shows it on the table at once, and
  not only once you sit back down.
- A search finds cards in a collection that nobody has scrolled to since the server started.
- Set boosters from Zendikar Rising to Wilds of Eldraine have their List cards and are sold.
- One failed download no longer leaves a server without packs, or a card without its set symbol,
  until a restart.
- A setting that cannot be read costs that setting, and not all of them.
- A name, note or search you are typing is not lost when somebody else does something, and going
  off to import a list or read the guide brings you back to where you were.
- A hand put on the bottom of a nearly empty library is not shown to the table.

**For server owners**

- The first start builds the card index again, which downloads Scryfall's card file once, about
  56 MB. The first look at a set may fetch a few more of MTGJSON's files than before.
- The mod asks Scryfall for searches at most twice a second and stops asking for as long as it is
  told to. Card files already on the disk are read without waiting for that.
- `modes.replays` takes `disabled`, `no` and `never` for off. They used to keep every replay.
- `table.max_cards_per_session` is enforced now, between 100 and 5000.

## 1.0.0

The first public release.

**What you get**

- A table block, three blocks by three, that seats two; four in a line seat eight. Chairs, shop
  counters, Scorekeeper's Desks, collections and display cases to furnish a card room, in every
  wood and in three stones.
- A card game played the way it is at a kitchen table: real cards from Scryfall, a hand nobody
  else can see, and no rules engine. Dice, a coin and the planar die, life, counters, commander
  damage and tax, tokens, emblems, blank cards to write on, the dungeons, a game log and Undo.
- The board on the table block itself, which anyone nearby can watch, and a flat board one key
  away.
- Collecting: packs in loot and in village card shops, sold for Mana Coins found in chests;
  collation from each set's real print sheets; packs torn open one card at a time; collections you
  can search; a deck builder; drafts and cubes; trades; loaner decks; playing for keeps, only when
  everyone agrees.
- Swiss tournaments run from a Scorekeeper's Desk, with a round clock, standings, a top-eight cut
  and prizes.
- Replays of finished games, a six-step lesson, an in-game guide, keys you can rebind, and twelve
  looks a resource pack can extend.
- NeoForge and Fabric; singleplayer, LAN and dedicated servers. On NeoForge, Create's Display Links
  and Deployers, and tables on Create Aeronautics ships.

**New since 0.3.5**

- An icon, shown beside the mod in the mod list on both loaders.
- A table opens on the board on the table block. The flat board is a key away (V), and once chosen
  it is remembered.
- Every other player's hand is held at the edge of their mat, as a fan of card backs, on both
  boards. A hand shown to you is laid out as a row you can read.
- Commander damage takes life as well, and giving it back gives the life back. Crouch-click a life
  total to record it.
- Counters are written on the felt beside each player's life total.
- A refused action at the table is shown on the board as well as in chat. So are time being
  called, each extra turn, and a match recorded at time.
- On the table block, a game played for keeps shows its pot, which sits on top of whatever stands
  where it lies; a card on somebody else's mat is marked with its owner; emblems and written cards
  show their writing.
- A player alone at a table can take back their own shuffle or draw with Undo.
- A key bound to a table action does that action at the board, even if it is also your chat key
  or F1.
- The draft screen has a Done button, the deck screen says what each click does, and the trade
  screen says "Not agreed: the offer changed." when the offer moved as you agreed.

**Changed**

- Nothing on the board states a rule any more: "Going first: no draw this turn" is gone.
- Taking back a shuffle, or a draw of your own library, needs everyone at the table to agree,
  because it would show you your library's order. A seat taken, a deck put down and who goes first
  are never rewound.
- The key list, the help lines and the guide name the key each action is on now, rebound or not.
- The flat board no longer draws the world under it, and both boards draw far less each frame; a
  room full of tables no longer reloads card art over and over.
- The board's panels are spaced for the text size you choose, and writing on a blank card shrinks
  to its smallest size before a word is cut.
- V frames the table for the view you actually have when slowed or sped up.

**Fixed**

- Dying while a pack is open no longer loses the pack. Anything handed to a player who has died -
  cards from a pack, a prize, a draft pool, a deck back from a table, a pot - is kept for them and
  handed over when they respawn.
- Opening the last pack or box in your hand by clicking no longer deletes what it gives you, and a
  stack that only partly fits a creative inventory is no longer cut short.
- A collection in any wood drops as that wood. Breaking a collection, a display case or an engraved
  trophy in creative keeps what it holds.
- A deck or a pot goes to its owner wherever they are on the server.
- An explosion no longer destroys a table with a game on it, an occupied chair, a desk running a
  tournament, a collection or display case with cards in it, or a trophy someone won.
- A face-down card in its holder's hand, a hand shown to an empty chair, and a move naming a card
  the sender cannot see no longer give anything away.
- Nobody is staked in a game for keeps without their own yes, and nobody who was never asked is
  seated in it or takes its pot.
- A card put in a display case keeps its story, and so do cards built into a deck from a list,
  two cards made into a deck, and a deck poured back into a collection.
- A counter named like a power and toughness no longer breaks every client at the table.
- At a long table played apart, a highlight no longer lights the table next door.
- The lesson's Back, Skip this, Restart and Leave buttons can be clicked.
- The flat board takes no click where it draws nothing, and a watcher's camera keys move the view.
- The collection, the setup screen, the lobby and the replay list say on screen when a button is
  refused, a set clicked on the set list is answered, and an import pressed twice ends on the deck
  it made.
- A pass taken back with Undo stops counting toward a tournament table's extra turns, and a top-cut
  winner who drops concedes the next match.
- A draft pick is taken from the pack it was made on or not at all; Take comes back if the server
  never answered; a card with no details, or a pick made out of reach of the tables, says why.
- A download that stops halfway gives up instead of tying up the server until a restart, the list
  of every set is downloaded only once, and names typed into a collection's keys are looked up off
  the server's main thread.
- A pack that arrives while another screen is open goes back to it afterwards, and a second pack
  waits its turn.
- On Fabric, every display case shows its card through the glass.
