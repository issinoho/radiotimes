# Changelog

## 0.8.10

- **No more endless "Connecting…" on devices that can't show a
  channel's picture**: if a channel's video is in a format the device
  has no decoder for, the player now says so ("This device can't play
  this channel's picture (MPEG-2 video)") and stops, instead of playing
  the sound under "Connecting…" for good. Stopping also frees the
  HDHomeRun tuner. Seen with UK SD aerial channels, which are MPEG-2,
  on an Android tablet: Android only enables its MPEG-2 decoder on TV
  devices. Fire TV is unaffected and plays these channels as before.

## 0.8.9

- **A new TV gets its first guide sooner**: if the first guide download
  after linking fails, the app tries again after a minute, then after
  2, 4 and 8 minutes, and every 15 minutes after that. It used to
  show "No guide" for a quarter of an hour after one dropped download.
  Once a guide is showing, it still waits 15 minutes between tries.

## 0.8.8

- **Plex works away from home**: a Plex server linked through
  plex.tv/link is now reached through its own internet address when
  its home address doesn't answer, so a TV linked at home keeps its
  Plex libraries elsewhere (and the reverse). The server needs Plex's
  **Remote Access** turned on; Plex's relay isn't used. Links made by
  0.8.7 or earlier only know the home address: link Plex again
  (Settings → Link Plex account) to add the internet one.
- **Plex setup tells the truth about offline servers**: the wizard's
  Plex step no longer says "Found ✓" next to servers that don't
  answer, and its last screen no longer ticks Plex when none of them
  does. Servers that don't answer are listed as such, with a pointer
  to Remote Access.

## 0.8.7

- **Guide pictures no longer zoomed in**: a programme's picture in the
  guide's and the player's info panel is shown whole, at its own shape,
  instead of being cropped into a portrait box. Channels' own pictures
  are often square or wide; those used to show as a zoomed-in middle
  with titles cut off. Film posters look as before.

## 0.8.6

- **Plex episodes show their season's poster**: an episode's details
  page and the player's info panel now show the season's poster (or
  the show's, if the season has none) instead of a cropped frame from
  the episode.
- **Film posters on live channels** come from tvtimes: from tvtimes
  1.13.0, a film in the guide carries its TMDB poster (when tvtimes has
  a TMDB key) instead of the channel's frame grab, in the guide's info
  panel and the player's. Nothing changes in radiotimes for this.

## 0.8.5

- **Mark Plex items watched or unwatched**: hold OK (or press ☰) on a
  movie, episode or season for a menu to mark it watched or unwatched;
  a season marks all its episodes. A movie or episode's details page
  has the same button and shows **✓ watched**.
- **Remove from On Deck**: the same menu in On Deck removes an item
  without marking it watched. If the Plex server keeps listing it,
  radiotimes still hides it until you play it again.
- **Android TV Play Next**: on an Android TV box, Plex's On Deck also
  appears in the home screen's **Play Next** row, with artwork and
  progress. Selecting a card resumes it. The row may be switched off:
  Settings → Home screen → Customize channels → Play Next. Fire TV and
  Google TV home screens only show this row for apps from their own
  partners, so nothing appears there.

## 0.8.4

- **Plex servers that are down say so**: a Plex server that doesn't answer
  is marked **(offline)** in the channel list and setup wizard, under the
  name it last gave rather than its address, and Settings no longer counts
  it as connected. While the channel list is showing, radiotimes checks
  each minute and clears the mark when the server is back; no restart
  needed.

## 0.8.3

- **Pairing away from home**: the pairing screen now offers **Enter its
  address** next to **Pair with tvtimes** from the start, with a hint
  that away from home you type tvtimes' web address (e.g.
  `tv.example.com`) instead of searching, since the network search only
  finds tvtimes on the TV's own network. Pairs with a tvtimes behind a
  reverse proxy such as Nginx Proxy Manager; with tvtimes 1.10's stream
  relay, its channels then play away from home too. A typed `http://`
  address also tries `https://`, so a proxy that forces SSL still pairs.
- Error messages also hide the token in tvtimes relay stream addresses.

## 0.8.2

- **Plex audio in English, and an Audio button**: Plex films and episodes
  now always start on an English audio track when the file has one, even
  if the file marks another language as its default. To change language,
  open ☰ (or **More**) and press **Audio**; each press moves to the next
  track. The button only shows when there's more than one track. Files
  Plex has to convert for the TV get the same choice: Plex converts the
  track you pick, picking up where you were (and remembers it for your
  account).

## 0.8.1

- **Search channels by name**: a **Search channels** entry at the top of
  the group rail. Type part of a channel's name (spaces and case don't
  matter, so "bbc 1" finds BBC1) or its number, and the list narrows as
  you type. The keyboard's Search key moves to the results; Back, or
  moving to any group, ends the search.

## 0.8.0

- **Plex only, without tvtimes**: the wizard's tvtimes step has a
  **Skip: Plex only** button, so radiotimes can be used as just a Plex
  player. The channel list then shows your Plex servers and Settings.
  Pair with tvtimes in Settings at any time to add live TV, or clear the
  tvtimes link under Settings → Advanced to go back to Plex only.

## 0.7.6

- **Works with remotes that have no ☰ button** (onn and other Google TV
  boxes, some Fire TV remotes): live TV's details panel and guide, and
  the Plex player's details panel, could only be opened with ☰ or Info.
  Live TV's banner now has a **More** button: OK shows the banner, OK
  again opens the details (picture size, subtitles), and a third OK
  opens the guide. OK no longer hides the banner early; it still goes
  by itself after a few seconds. In the Plex player, a **More** button
  sits at the start of the controls' bottom row, beside subtitles and
  settings (OK, ↓, OK). ☰ and Info work as before.

## 0.7.5

- **Channels added in tvtimes now appear without a restart**: the
  channel list was read once when the app started, and a Fire TV keeps
  the app running behind Home for days, so a new source only showed up
  after a force stop. The list is now checked again every 15 minutes
  and whenever you come back to the app (at most every 5 minutes). It
  only changes on screen when tvtimes' line-up actually changed, and
  then the guide is fetched fresh so the new channels have programmes.

## 0.7.4

- **Zoom and Stretch now work on 16:9 streams with bars in the
  picture** (Pluto TV via FastChannels, most IPTV channels, some Plex
  files): they used to change nothing, because the video already had
  the screen's shape. On such a stream Zoom now enlarges the picture by
  4/3, cropping burned-in bars (4:3 fills the width, a letterboxed film
  the height), and Stretch widens it by 4/3 (4:3 stretched to full
  width). A video of a different shape from the screen behaves as
  before. Subtitles, the buffering spinner and Plex's controls stay
  where they were; the guide's corner preview always shows the whole
  picture.

## 0.7.3

- **Live TV gets Plex's ☰ panel**: ☰ (or Info) while watching opens the
  full details of what's on over the left of the picture: the whole
  description, time, category, poster where the guide has one, time
  left, and what's on later on the channel. ↑/↓ scroll it when it doesn't
  fit; CH+/CH− still change channel and the panel follows. Its buttons
  are **Guide** (focused first, so ☰ then OK reaches the grid),
  **Picture: Fit/Zoom/Stretch**, and **Subtitles: On/Off** when the
  stream carries a subtitle track. ☰ or Back closes it. The banner's
  hint line says so. Hold OK still cycles the picture size.

## 0.7.2

- **Settings says plainly what's connected**: a tvtimes section ("✓
  Connected · 553 channels · your-host", or "✗ Not connected") with
  **Pair with tvtimes** / **Pair again**, and a Plex section ("✓
  Connected · SmithPlex, docker-nuc", or "✗ Not connected") with **Link
  Plex account** / **Link again**; focus starts on whichever still needs
  connecting. The raw links and the phone page moved under
  **Advanced**, for when pairing or plex.tv/link can't be used. No token
  is shown anywhere, only the tvtimes host.
- Back during pairing (searching, typing an address, a code showing)
  returns to the first button instead of leaving the screen.

## 0.7.1

- **Long Plex descriptions scroll**: on a film or episode's details
  page and in the playback ☰ panel, the whole synopsis is shown and
  ↑/↓ scroll it (with credits and file details) when it doesn't fit; a
  "↓ more" hint says when there's more.
- **Setup leads with codes**: the wizard's tvtimes step leads with
  **Pair with tvtimes** and the Plex step with **Link Plex account**
  (plex.tv/link); the phone page and typed links are under **Other
  ways to connect**, which can now also take typed plex:// links.
- **Fixed: "Unknown Plex server" after Android restarted radiotimes**
  (after a crash, or a low-memory kill in the background) straight into
  a Plex screen: the servers and the tvtimes link are now set up when
  the app process starts, not only on the channel list.

- **Settings → Check for updates**: asks GitHub at once and, when a
  newer radiotimes is out, **Update to X** downloads it and opens Fire
  OS's installer, so updating no longer needs Downloader. The first time,
  Fire OS asks you to allow radiotimes to install apps; allow it and
  press Update again. Android only accepts an update signed with the
  same key as the installed app, and radiotimes checks the download is
  a newer radiotimes before handing it over.

- **The update notice shows within the hour** of a release: radiotimes
  now asks GitHub at most hourly (was every 12 hours, so a TV that had
  just checked wouldn't notice a new release until the next day).

## 0.7.0

- **Pair with tvtimes**: setup (and Settings) can now pair the TV with
  tvtimes instead of copying a link. The TV searches your network for
  tvtimes (or takes its address), shows a code, and you enter it in
  tvtimes under Settings → Devices; the TV gets its own feed token,
  which you can revoke there on its own. Needs a tvtimes with device
  pairing (tvtimes 1.4.0); the phone page and typed links still work
  with any tvtimes.
- **Plex ☰ panel fits however long the details are**: a long synopsis,
  cast and file line no longer push the buttons' hint ("☰ or Back to
  close") off the bottom of the screen; the details give way instead.

- **Watch history in tvtimes**: what you watch on live TV is reported
  back to your tvtimes account, like tvdinner's `--report-watch-state`,
  so tvtimes can show what's been watched. Each watch is sent as start
  and stop times (cut at programme boundaries, under 5 s ignored) with
  the Fire TV's name; only channels from your tvtimes link, a minute
  after you stop watching and every 15 minutes. tvtimes ignores repeats,
  so the last week is resent each time and nothing is lost to an outage.

## 0.6.0

- **Live channels reconnect by themselves.** A dropped or frozen stream
  is retried automatically (after 1, 2, 4, 8, 15 s, then every 30 s, the
  stream re-resolved each time) while the banner says "Lost the stream.
  Reconnecting…"; it gives up after 10 minutes without a picture. Covers
  network errors, a stream whose connection closes (previously the
  picture just froze), no progress for 20 s, and falling behind a live
  window (rejoins live). Formats the device can't decode still fail at
  once, since retrying can't help.
- **Plex files the device can't decode play anyway.** If the TV can't
  decode a file as it is (an HEVC/10-bit video, an audio format it lacks),
  radiotimes switches to a version converted on the fly by your Plex
  server (H.264/AAC), at the same position, with seeking, resume and
  subtitles working as before. The server stops converting when you
  leave.
- **tvtimes favourites and watchlist**: a "★ Favourites" group with the
  channels starred on your tvtimes account, and a "Watchlist" group with
  the upcoming airings flagged there ("Today 21:00 · Title"), soonest
  first. OK tunes the channel. Refreshed every 15 minutes.
- **Previous channel**: ◀ (left) in the live player flips back to the
  channel you were watching before (the remote's Last key too, where it
  has one); the banner shows "◀ back to …". Channels raced past while
  zapping don't count.
- **Update notice**: when a newer radiotimes is released, the channel
  list's header says "Update X available · Downloader code 8716486".
  It checks GitHub at most every 12 hours; the update itself is still
  done through Downloader.

## 0.5.1

- **Subtitles on/off in the Plex ☰ panel**: a "Subtitles: On / Off"
  button, shown whenever the item has subtitles (in the file or attached
  in Plex). Turning them back on picks a track in the device's language.
  Attaching subtitles online always switches them on.
- **Everything in the ☰ panel fits on screen**: all three buttons with the
  longest labels, and the subtitle results (the panel drops the summary
  and credits while you choose). The player's own controls no longer pop
  up by themselves (on an error) and take focus from the panel.

## 0.5.0

- **Picture size**: Fit, Zoom (fills the screen, crops the edges -- for
  4:3 channels or letterboxed films) or Stretch. Hold OK to cycle, in live
  TV and Plex; remembered between sessions. Also a button in Plex's ☰
  panel.
- **Online subtitles for Plex**: ☰ → Find subtitles online lists results
  from your Plex server's own subtitle search (OpenSubtitles; no account
  or API key needed). Pick one and Plex downloads and attaches it to the
  item (so your other Plex apps have it too) and it switches on where you
  are.
- **Dark channel logos** (TCM's black-on-transparent one) are now shown
  inverted or on a light plate instead of disappearing.
- **Play/pause, ⏩ and ⏪ work in the Plex player straight away**, without
  pressing OK first.

## 0.4.2

- **Plex player: programme information.** OK while watching shows the
  controls with a banner: show, season and episode, title, year,
  certificate, rating, genres, a short summary, position, time left and
  when it ends. ☰ (or Info) opens the full details over the picture:
  complete summary, director, cast, studio and file quality. Back or ☰
  closes it. A second OK pauses (the controller's play/pause has focus).

## 0.4.1

- **Fix: phone setup page failed with ERR_TOO_MANY_RETRIES** and could
  close radiotimes. A connection that sent nothing (phone browsers open
  spare ones) timed out with an uncaught error that crashed the app, and
  Chrome's attempt at https:// got a garbled reply. The setup server now
  never lets a connection crash the app, refuses https at once so the
  browser falls back to http, reads requests as bytes with size limits,
  closes connections without cutting replies short, and logs each request
  (`setup |` in logcat, without the code or links).

## 0.4.0

- **First-run setup wizard**: Welcome → tvtimes → Plex (optional) →
  Ready. The phone setup page runs throughout, so links sent from a phone
  show up as each step completes ("Connected ✓ 552 channels", "Found ✓
  SmithPlex, docker-nuc"); typing with the remote is still offered.
  Settings keeps the one-page setup screen for later changes.

## 0.3.0

First release.

- **Live TV** from a tvtimes account: channel groups, logos, now/next, a
  details panel; fullscreen player with channel up/down and a now/next
  banner; HDHomeRun DVB channels (audio-description tracks skipped, MPEG
  Layer II audio decoded).
- **Guide**: ☰ opens a channels × time grid over the picture, which keeps
  playing in the corner; OK previews a channel, OK again shows full
  programme details.
- **Plex**: any number of servers; search, On Deck, libraries (All /
  Recently Added / Recently Released), shows, seasons, episodes; a details page with Resume / Play from the start;
  skip intro / skip credits / next episode; audio and subtitle tracks
  (including Plex's sidecar subtitles); progress reported back to Plex.
- **Setup without typing tokens**: scan the QR code on the TV and paste
  links on your phone, or Link Plex account at plex.tv/link.

## 0.2.0

Unreleased development builds (Phase 1: live TV).
