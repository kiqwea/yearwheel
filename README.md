<p align="center"><img src="docs/images/logo.png" width="640" alt="Yearwheel: a seasons mod for Minecraft"></p>
<h1 align="center">Yearwheel: a seasons mod for Minecraft</h1>
<p align="center"><b>Four seasons, weather and survival driven by real temperature, for Minecraft 26.4.1 on Fabric.</b><br>
Snow, fire, wind, water, animals and you: everything lives by the degrees.</p>
<p align="center"><a href="https://github.com/kiqwea/yearwheel/releases/latest/download/yearwheel.jar"><img src="docs/images/download-en.svg" width="380" alt="Download the mod"></a></p>
<p align="center"><a href="https://github.com/kiqwea/yearwheel/releases/latest/download/yearwheel.mrpack"><img src="docs/images/pack-en.svg" width="270" alt="Download the pack"></a></p>
<p align="center">The mod needs Fabric and Fabric API. The pack has everything in one file. <a href="#installation">How to install</a></p>
<p align="center">
<img src="https://img.shields.io/badge/Minecraft-26.4.1-5b8731" alt="Minecraft 26.4.1">
<img src="https://img.shields.io/badge/loader-Fabric-dbd0b4" alt="Fabric">
<a href="https://github.com/kiqwea/yearwheel/releases/latest"><img alt="Latest version" src="https://img.shields.io/github/v/release/kiqwea/yearwheel?label=version&color=e08a2c"></a>
<a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-4c8bf5" alt="MIT license"></a>
</p>
<p align="center"><b>English</b> · <a href="README.ru.md">Русский</a></p>

<p align="center"><img src="docs/images/year.webp" width="800" alt="A year in the forest: rain, a thunderstorm, falling leaves, a blizzard and a thaw"></p>
<p align="center"><i>One place in the forest over a whole year: rain, a thunderstorm, falling leaves, ice on the lake, a blizzard, a thaw.</i></p>

<h2 align="center">A warm home</h2>
<p align="center"><img src="docs/images/home.webp" width="800" alt="A warm home"></p>
<p align="center">Light the stove in winter: warmth gathers under the ceiling first, then spreads through the room. The degrees in the picture are shown by the mod itself.</p>

<h2 align="center">The storm</h2>
<p align="center"><img src="docs/images/storm.webp" width="800" alt="The storm"></p>
<p align="center">The wind heaps snow against everything in its way, and the flat roof of the shed gives in.</p>

<h2 align="center">The farm through the year</h2>
<p align="center"><img src="docs/images/fields.webp" width="800" alt="The farm through the year"></p>
<p align="center">It sprouts in spring and ripens in summer, and the first frost kills whatever is left.</p>

<h2 align="center">The sandstorm</h2>
<p align="center"><img src="docs/images/hot.webp" width="800" alt="The sandstorm"></p>
<p align="center">A thunderstorm in the desert raises the sand and leaves it at every wall and stone.</p>

## And more

- **Degrees decide everything.** They depend on the biome, the season, the hour, the height, the wind and the fires nearby. Press `H` to see them in the air.
- **You freeze and overheat.** A fur lining can be sewn into armor.
- **Copper carries heat,** and makes a warm floor.
- **Water dries in the heat,** and rain fills puddles and lakes.
- **Dunes creep across the desert,** and in a drought fire runs through the grass with the wind.
- **Animals heat their barn,** and villages light a campfire in winter.
- **Every land of the Nether has its own temperature,** and a portal warms the room.

<details>
<summary><b>All the mechanics in detail</b></summary>

### The year

A year lasts 48 in-game days, 12 for each season. A new world starts on a random day of the year, so you may begin in summer or in hard frost. Days are longer in summer, nights in winter.

### Trees and crops

Leaves turn yellow, orange and brown, fall, and leave bare branches. Every tree has its own shade and its own pace. Leaves you placed yourself never change. Grass and flowers wither in the cold and grow back in the same spots.

Each crop has temperatures it likes and a frost it cannot survive. Harvest before the first frost, or heat a greenhouse.

### Snow and ice

Snow piles up layer by layer and melts without leaving water. After a blizzard it is loose, and leather boots make walking easier. Paths appear where people walk often. Rivers freeze from the shore, thin ice cracks under your feet, and magma under the water keeps a hole open.

### Heat and smoke

Campfires, furnaces and lava warm the air and the walls around them. Hot air rises, so it gets warm under the ceiling before it does at the floor. Wood and wool hold the heat, copper carries it, an open door lets in a draught, and frost grows on cold windows. Red-hot blocks glow and burn.

Thick smoke in a closed room is dangerous, so a campfire indoors needs a way out for it. A 1×1 shaft or a hole in the roof is enough. The chimney may run up to three blocks sideways, it does not chill the house, and it warms the rooms it passes.

### The player and warm linings

Players freeze in the cold and overheat in the sun, and both can kill. On easy difficulty they leave you half your health, on peaceful they do no harm. Leather clothes, fire, hot food and a closed shelter help, and so does any hat in the sun. In a new world, cold and heat do no damage for the first 10 minutes.

Metal armor does not keep you warm, but you can sew leather of any color into it. The fur shows on the player and on the armor's icon.

<p align="center"><img src="docs/images/lining.webp" width="560" alt="Armor without and with a lining"></p>

### Wind and storms

Every world has a direction its wind mostly comes from. The wind turns slowly from day to day, it is stronger in autumn and strongest on mountains. The arrow next to the thermometer shows where it blows relative to where you look: up means straight away from you, orange means a storm. Press `J` to see where the wind comes from and how hard it blows.

In blizzards and sandstorms, snow and sand settle on the windward side of walls, fences, stones and ledges. An ordinary storm piles up to a block and a half. Later the sand slowly spreads out, and the snow melts in the warmth. A rare severe storm can bury a fence and a window. Little piles up at a door, so you can always get out.

Wind chills you in the open, and it is warmer behind a wall or in a forest. Campfire smoke drifts. Elytra and boats are faster with the wind and slower against it.

### Desert, water and drought

Dunes up to three blocks high creep across the desert. They keep away from buildings and villages. A thunderstorm becomes a sandstorm: the sky turns orange and you can hardly see. The land itself does not change, blown sand lies on top of it.

In great heat water dries, no matter who placed it, and next to red-hot blocks it boils away. In the shade it stays, and big rivers and seas never dry. Rain gives lakes back their old level. Villages in deserts and savannas roof the water of their fields.

About one summer in five brings no rain. Bare ground and water stop the fire.

### The Nether

Every land has its own temperature: 0° in the soul sand valley, 24° in the warped forest, 34° in the crimson forest, 38° in the wastes and 52° in the basalt deltas. It is hotter still by the lava. In the hottest places the heat hurts slowly and always leaves you at least three hearts, and fire resistance protects you completely. Nether heat damage can be switched off in the settings.

A portal warms the room it stands in. Outdoors in winter it is only warm right next to it.

### Animals and villages

Animals need a warm barn, and together they heat it themselves. Wild herds shrink in winter and recover in spring. Villages light a campfire by the bell, and the villagers gather around it. In a blizzard, skeletons and zombies turn into their winter kin.

### Roofs

A flat roof of planks, wool or glass more than 5 blocks wide inside can cave in under deep snow. Cracks and dust come first, then the cracked piece falls all at once. Put in beams, or clear the snow with a shovel in time. Snow does not break villages.

</details>

Also: spring mist, fireflies, quiet seasonal sounds, breath you can see. Works in single player and on servers, on Vulkan and OpenGL, with or without Sodium. Tested on a server for a full in-game year.

> [!NOTE]
> The mod changes the world: snow, ice, grass, water and blown sand. Back up an old world before you add it.

## Installation

### The easy way: the pack

For launchers that open `.mrpack` files, such as [Hearth](https://github.com/kiqwea/hearth-launcher-releases), [Modrinth App](https://modrinth.com/app) or [Prism Launcher](https://prismlauncher.org/download/). The launcher installs Minecraft, Fabric and Fabric API for you.

1. Download [`yearwheel.mrpack`](https://github.com/kiqwea/yearwheel/releases/latest/download/yearwheel.mrpack). Do not unpack it.
2. Add it to the launcher:
   - Hearth: press «Новая сборка» (new build), then «Из файла .mrpack» (from a file) and «Установить» (install).
   - Modrinth App: create a new instance (the `+` button), choose the "from file" option and pick the downloaded file.
   - Prism Launcher: drag the file onto the launcher window, or press Add Instance and choose import.
3. Start the new Yearwheel instance.

<details>
<summary><b>By hand or on a server</b></summary>

### By hand: the regular launcher

1. Install [Fabric Loader](https://fabricmc.net/use/installer/) 0.20.1 or newer for Minecraft **26.4.1**.
2. Download [Fabric API](https://modrinth.com/mod/fabric-api/versions?g=26.4.1) for 26.4.1.
3. Download [`yearwheel.jar`](https://github.com/kiqwea/yearwheel/releases/latest/download/yearwheel.jar). It is always the latest version, older ones are in [Releases](https://github.com/kiqwea/yearwheel/releases).
4. Put both `.jar` files into the `mods` folder:
   - Windows: press `Win + R` and open `%APPDATA%\.minecraft\mods`
   - macOS: `~/Library/Application Support/minecraft/mods`
   - Linux: `~/.minecraft/mods`
5. Choose the Fabric profile in the launcher and press Play.

### On a server

Put the same two files into the server's `mods` folder. Players need the mod too, otherwise they will not see the seasonal colors and bare trees. The server needs Java 25.

</details>

**Want to see winter right now?** In a world with cheats, run `/season set winter 6` and wait about 20 seconds.

## Commands, keys and tips

<details>
<summary><b>Commands</b></summary>

For operators, or in a world with cheats.

| Command | What it does |
| --- | --- |
| `/season get` | Shows the date |
| `/season set <season> [day]` | Jumps to a date, for example `/season set autumn 6` |
| `/season add <days>` | Moves the calendar |
| `/season temp` | Shows the temperature where you stand and what it is made of |
| `/season wind` | Shows the direction and strength of the wind |
| `/season perf` | Shows how much time the heat takes to compute |
| `/season restore` | Gives back grass, flowers and water, takes puddles, water roofs and blown sand away in loaded chunks and pauses the mod. Use it before you remove the mod |
| `/season resume` | Lets the seasons change the world again |

Seasons: `spring`, `summer`, `autumn`, `winter`.

</details>

<details>
<summary><b>Keys and settings</b></summary>

| Key | What it does |
| --- | --- |
| `H` | Shows and hides the air temperatures around you |
| `J` | Shows the season, the day and the wind |

You can change the keys in the controls settings, under Yearwheel.

Almost every number is in `config/yearwheel.json`: season length (12 days by default), climate, colors, snow, heat, smoke, the player's body, animals and roofs. Fahrenheit and the place of the on-screen display are there too. The game rule `yearwheel:roof_collapse` turns roof collapses off.

Wind, dunes, sandstorms and severe storms, drying water, water roofs, fire in a drought and Nether heat damage can each be switched off, and the chance of a drought is there too. To hide the wind arrow, use `wind` in the `hud` section.

</details>

<details>
<summary><b>Good to know</b></summary>

- **Lining:** in the inventory, pick up a leather piece and right-click armor of the same kind with it. Right-click with an empty cursor to take it out again.
- **Thermometer:** glass, redstone and a copper ingot in a column, top to bottom.
- Torches only warm the spot next to them. Burning candles give a little warmth, several candles slightly more. Neither will heat a room.
- Copper without wax turns green over time and carries less heat. A double window holds heat better than a single one.
- For a warm floor, use copper or a passage with hot air from a campfire.
- One furnace needs no chimney, several do. Put a campfire right under its chimney: a 1×1 shaft is enough for one, two or more need a wider one.
- Blocks, stairs and slabs next to lava get red-hot and burn. Sneaking over them is safe.
- Frozen water does not water farmland. Ice and snow layers melt in the warmth, even if you placed them.
- In the hot sun an infinite 2×2 water source does not refill. Put a roof over it.
- Wild herds recover with time. Animals you have fed, named or led on a leash are yours to look after.

</details>

**Before you remove the mod**, take the linings out of your armor and run `/season restore`. The world opens without the mod, and your builds and armor stay. Thermometers and any leather left inside armor are lost.

<details>
<summary><b>Building from source</b></summary>

You need JDK 25.

```
git clone https://github.com/kiqwea/yearwheel.git
cd yearwheel
./gradlew build
```

The mod appears in `build/libs`. On Windows, use `gradlew build`.

</details>

## License

[MIT](LICENSE). Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
