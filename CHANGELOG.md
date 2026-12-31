# Changelog

## 0.2.3+26.4

- Fuller credits, and a few texts are reworded. Nothing else has changed.

## 0.2.2+26.4

- After a quill was put in or taken out, it takes 10 seconds until that atlas's quill can be moved again. Every change joins two
  whole maps, and doing it over and over slowed down everyone else's. The tooltip counts down.

## 0.2.1+26.4

- A modified client could ask the server for the map of any atlas. It no longer can.
- With an unnamed quill, a copy of somebody else's public mark that you had kept could be used to change theirs.
- Deaths are no longer marked in an atlas that you have dropped or given away.
- Zoomed far out in a large window, part of the map stayed empty. All of it loads now; in very large windows you can't zoom out
  quite as far.
- If the server can't write a map file, such as when the disk is full, it keeps the changes and tries again.
- Taking an atlas from a lectern respects spawn protection.
- Saving an atlas with thousands of maps no longer holds up the server, and long journeys no longer use more and more memory.

## 0.2.0+26.4

- **Quills** share a map: with everyone, or with those whose quill has the same name. Both maps are joined when you put one in,
  and you keep everything when you take it out. The map screen says whose map it is.
- **Marks** are private or public, each on its own.
- **Banners with a name** are on everybody's map.
- **An atlas holds 16384 things**, empty maps included, and printing takes those first.
- Printing the same place again gives a copy of the same map.
- A map is read again each time it is put in.
- A book now makes a separate copy of an atlas instead of one that shares its map. Copies from 0.1 go on sharing.
- People with the same named quill show as faces on the map.
- New setting to keep the atlas on death.
- The game keeps a server's map on your computer and the server only sends changes. Saving no longer holds up the game.
- Printed maps of caves no longer draw over the surface when they are put back in.

## 0.1.0+26.4

First version: an atlas that maps at every scale, a world map and minimap, marks, map storage, and printing maps for item
frames.
