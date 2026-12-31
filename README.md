# Waybook

<img src="src/main/resources/assets/waybook/icon.png" alt="Waybook icon: a map atlas" width="96">

One atlas for all your maps, for Minecraft 26.4 (Fabric). The Map Atlas draws the land around you as you travel, shows it as
a world map and a minimap, keeps your maps at any scale, and prints real maps for item frames.

Install it on the server and on every client. It needs Fabric API. Mod Menu is optional and adds a button to the settings.

**This is a test build.** What has been tested and what hasn't is listed [below](#testing). Please report problems under
[Issues](https://github.com/THENATHE/waybook/issues).

## The atlas

Craft it from a book, a map, and a slimeball or honey bottle. With a filled map, that map is in the atlas from the start.

- **It maps by itself** while it is anywhere in your inventory, in vanilla's map colors, and needs no maps in it to do so. It
  covers every scale from 1:1 to 1:16 at once. Sneak and use it to pause.
- **Worlds with a ceiling** such as the Nether have a map for every 32 blocks of height. Caves in the Overworld can be mapped
  the same way with the *Map caves* setting, which is off by default.
- **On a lectern** everyone can read it. Sneak and use the lectern, or press *Take*, to get it back.
- **Craft two atlases together** to combine everything in them. Craft one with a book for a separate copy of the map as it is
  now, with its public marks but without its maps and quill.

## Sharing a map: the quill

An atlas is yours alone until you put a quill in it, which you craft from a feather and an ink sac.

| In the atlas | The map screen says | Who shares the map |
|---|---|---|
| No quill | Personal | Nobody |
| A quill without a name | Public | Everyone with an unnamed quill |
| A quill named on an anvil | Private: *name* | Everyone whose quill has the same name; capitals and extra spaces don't matter |

- **Put it in** by clicking the atlas with it, by crafting, or with the button at the top left of the map screen. Your map and
  the group's are joined, and where both know a place, the one who saw it last is right.
- **Take it out** with Shift and a right click on the atlas, or a Shift-click on that button. You keep everything the group had
  until then.
- **After each change** the atlas needs 10 seconds before its quill can be moved again.
- **Marks are private or public**, each on its own. Only public ones go to the group. With an unnamed quill, a public mark can
  only be changed by who made it or an operator. With a named one, everyone in the group can change and delete them.
- **People with the same named quill** see each other's faces on the map. An unnamed quill never shows anyone.

## The world map

Press **M** or use the atlas. Drag to move and scroll to zoom. The buttons at the top switch worlds and layers.

- **Marks:** right-click the map to add one with a name, icon and color, and right-click a mark to change it. Click a mark to
  track it; it then stays on the edge of the minimap.
- **Banners with a name** are on everybody's map, wherever they stand and whether you have been there or not. Use the atlas on
  one without a name to put it there too.
- **Deaths** with the atlas on you are marked where they happened, for you alone unless you make the mark public.
- **Shift-click** teleports players who are allowed to use commands.

The **minimap** can be in any corner, in several sizes, and can turn with you. It can also show coordinates, the biome, marks
and creatures. Zoom it with **=** and **-**.

## Maps and item frames

- **Put maps in** by clicking the atlas with them, by crafting, or with *Put in all my maps*. It is as if you held the map in
  your hand: what it shows is added to the atlas, and it is kept up to date. An atlas holds 16384 things: its quill, and maps
  of every scale, empty ones included.
- **Take them out** by right-clicking them in the *Maps* list, or the atlas in your inventory with an empty hand.
- **Print new ones:** press *Print*, pick a scale, drag over an area up to 16 by 16 maps, and confirm. Each takes one empty
  map, first from the atlas and then from your inventory, except in creative mode.
- **The atlas remembers its prints.** The same place at the same scale gives a copy of the same map, not a new one.
- Printed maps follow the atlas as you explore. Hold Shift when you confirm for new maps that stay as they are.

## Settings

Everyone sets their own minimap and map screen, and can hide the name of their quill (`config/waybook-client.json`). The server
decides how far and how fast atlases map, caves, the cost of printing, death marks, whether people with the same quill see each
other, and whether players keep their atlas when they die, which is off by default (`config/waybook.json`).

## Good to know

- What atlases know and the maps in them are in the world's folder under `data/waybook`. A world backup includes it.
- On a server, your game keeps what it has seen of the map in the `waybook-cache` folder, so that the server only sends what has
  changed. You can delete the folder at any time.
- Joining and leaving a group is done bit by bit, so with a large map it takes some seconds until everything is there. It goes
  on after a restart.
- A map that was put in or printed while you shared a map goes on following that group's map.
- Atlases that were copied with Waybook 0.1 still share one map.
- Atlases from the Map Atlases mod are not converted. Take their maps out first, then put them in a Waybook atlas.
- An atlas that burns or despawns takes its maps and quill with it.
- A banner only shows on a printed map if its chunk is loaded while you print.

## Testing

Unit tests cover how maps are stored, scaled and merged, which side wins, merges that were cut short, files from 0.1, saving
again after a failure, marks and who may change them, names of quills, and the maps in an atlas. In a client on 26.4:
crafting, copying and combining; mapping the Overworld, a cave and the Nether; the world map, minimap and marks; putting
quills in and taking them out, with another atlas in the group; named banners; printing the same place twice; a full atlas
with 16383 maps; an item frame; a lectern; and keeping the atlas through twelve deaths. On a dedicated server with one
player: what the client keeps between visits, and that only differences are sent. Not tested: several players at once (their
faces on the map, two people editing marks), long play, very large explored areas, graves from other mods, and other map
mods.

## Credits

Waybook is written from scratch. The idea of an atlas that holds maps comes from **Map Atlases** by Pepperoni-Jabroni, continued
by MehVahdJukaar, and that of an atlas as a world map from **Antique Atlas**. The recipe and
several controls, such as sneaking to pause and taking the atlas off a lectern, follow Map Atlases. No code, files, text or
art from either is in Waybook.

The House look of the settings screen follows the menu styling of VoxelSprout UI, the library inside Buildprint and Sorted, with
written permission from its author, L4stIdi0t: its colours, measurements and the way its panels and controls are drawn are
closely modelled on that library. No files or assets from those mods are included.

## Licence

MIT, see [LICENSE](LICENSE).
