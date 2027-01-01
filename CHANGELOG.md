# Changelog

What changed in each MemoCtrl release. Every release on the [Releases page](https://github.com/VoidedKN0X/MemoCtrl/releases) also lists the exact changes in that build.

To publish a new version: bump `versionCode` and `versionName` in `app/build.gradle.kts`, add a section here, and push to `main`. Pushes without a version bump only build; they don't make a release.

## v0.16.11 (2027-01-01)

Checked before this release was published, with test builds shrunk like the released ones, made-up memos, a stand-in for a Memos server on a computer, and without a crash. **On a Samsung Galaxy S9:** updated from 0.16.10 with the app lock on, where the PIN, the sign-in and a changed setting stayed and a wrong PIN was refused; another PIN; the lock turned off and on again with a restart after each; the PIN page on its side in German with the largest text; a memo typed on a phone on its side, turned and posted. A draft was there again after the lock was turned off and the app was ended at once, after leaving the app in the middle of typing, and, with its picture, after the PIN. **On an Android emulator, without real sound:** the lock coming on while a voice memo was recorded, also with the app ended by Android; "Keep draft" with a recording, then opened again, turned, thrown away and posted; two drafts with a recording each that became one, where both recordings still played; a recording taken out while it was being sent, after its answer got lost and with the server away: gone from the server each time, in the last case after the next sync. With 0.16.10, the first two stayed there. A memo changed here and deleted elsewhere meanwhile kept its text and its recording. The pages, panels, menus and questions were looked at in German and French with the largest text, and in German on a phone on its side with ordinary and the largest text; in English, the lowest field of each page was typed in, upright and on its side. **Not tried:** a real Memos server, the fingerprint, and recording on a real phone. **Known:** with the largest text, the page titles "Memo bearbeiten" and "Modifier le mémo" break inside a word.

### Fixed
- **A voice memo isn't lost any more when the app lock comes on, or you leave the memo, while it is being recorded or right after.** It was thrown away. What was recorded up to then is now added to the memo.
- **"Keep draft" keeps the pictures, files and recordings too.** Only the text was kept; they were gone from the memo when it opened again. What was lost that way before can't be brought back.
- **A memo that you have open stays when it is deleted somewhere else meanwhile.** What you typed or recorded is kept on the phone and isn't thrown away with the memo.
- "Move memos to a server" keeps the memo you hadn't posted yet when the server account has one too: both are in one draft now, with their files. The one from the phone was thrown away.
- A picture or file that you take out while it is being sent, or whose answer from the server got lost, is deleted on the server too. It stayed there without a memo. When the server can't be reached just then, that is done with the next sync.
- Without a server, the empty list of memos says that they stay on this phone. It said that they sync to your server.
- The page you are on, and a file you are just saving, stay when MemoCtrl finds after a restart that you have to sign in again. The saved file could be left empty.
- **Searching on a phone on its side.** The search field stood behind the keyboard. The page's title makes way now while the keyboard is open.
- **Writing a memo on a phone on its side.** With the keyboard open, the page's bar and its two rows of buttons took all the room, and the text couldn't be seen. Now only the text is there while you type: "Post", the buttons for formatting and those for adding pictures, files and recordings are away, and come back when you close the keyboard.
- With the keyboard open on a phone on its side, the buttons of a question come right after its field, one swipe away. They stood behind the keyboard.
- The list of reactions, and the panel for linking a memo, can be scrolled and read to their end on a phone on its side.
- With large text, names and explanations are no longer cut off after one or two lines.
- Turning the app lock off in the same moment as a sign-in or a draft was being saved could leave it sealed with a lock that was gone, so that it couldn't be opened any more. Found by reading the code.
- A settings file asked for just before Android closed MemoCtrl is still empty when your accounts can't be read; that empty file is deleted now. Nothing is deleted while the app waits for your PIN.

## v0.16.10 (2026-12-29)

Checked before this release was published, on a Samsung Galaxy S9 with test builds shrunk like the released ones, made-up memos, a stand-in for a Memos server on a computer, and without a crash. **Update:** from 0.16.9 with the app lock on; the PIN and the memo stayed, and a wrong PIN was refused. **Questions:** the place of a memo, a new saved view, a tag's new name, the map and the missing microphone access, upright and on its side, with ordinary and the largest text; most of them also with large text in between. With ordinary text and the phone upright, those that 0.16.9 was compared for look the same. "Forgot PIN?" with the largest text in German and English could be read to its last letter, upright and on its side. A place typed in stayed when the phone was turned. **With the server:** signing in, a memo posted, a view saved, and one that the server refused, with its reason in the question. **The privacy text** was seen to its last word in English, Dutch, French and German with the largest text. **Not tried again,** because nothing in them changed: turning the lock off and on, the fingerprint and the light theme. **Not tried:** a real Memos server, and the question about a sign-in that got lost. **Known:** with the largest text, the buttons under a memo's place are behind the keyboard until you close it, as in 0.16.9; and a few long texts in the settings end in dots.

### Changed
- The privacy text in Settings names everything MemoCtrl connects to: your own Memos server and, only when you turn them on, OpenStreetMap for the map and other websites for their pictures.

### Fixed
- With large text or the phone on its side, a question's title and words scroll together, so the end can be reached.
- A question's buttons go under each other when they don't fit beside each other.

## v0.16.9 (2026-12-27)

Checked before this release was published, with test builds shrunk like the released ones, made-up memos, and without a crash. For the links, a stand-in on a computer took the place of a Memos server. **On a Samsung Galaxy S9:** updating from 0.16.8 with the app lock on, where the PIN and the memo stayed. A link to another memo was added and one was removed while a third had been made elsewhere: 0.16.8 removed that one, 0.16.9 kept it; when the list of links was refused, missing or partly unreadable, nothing was changed and a message came. **On that phone and on an Android emulator, with MemoCtrl ended by Android while the file page was open:** the settings were saved whole; and when they couldn't be read, no new file was left and an earlier one stayed as it was. **Only on the emulator:** saving over an earlier, longer file, which was replaced whole. **Only in automatic tests:** a file that couldn't be written to its end. **Not tried again,** because nothing in them changed: turning the lock off and on, the fingerprint, languages, large text and the light theme. **Not tried:** a real Memos server. **Known:** a link to a memo that you may no longer read isn't in the server's list, so it goes when you change that memo's links; and at the largest text size, three long texts in the settings end in dots.

### Fixed
- Linking a memo to another one, or removing a link, keeps the links that were made on another device after the memo was opened. Before, those were removed. When the list of links can't be read whole, nothing is changed.
- When your settings can't be read, exporting them leaves no empty file behind, also when Android closed MemoCtrl while you chose the file.
- A settings file that couldn't be written to its end is deleted, not left half.

## v0.16.8 (2026-12-26)

Checked before this release was published, on a Samsung Galaxy S9 with test builds shrunk like the released ones, a made-up account and made-up memos, stand-ins for a Memos server on a computer, and without a crash. **Changes:** a change three seconds after the last one, sent to a server that closes idle connections without a word, arrived once; a memo changed here and deleted on another device was sent again as one new memo, without photos, with a photo that this phone still had, with one it no longer had, and with a second photo added after the deletion, and the next syncs sent nothing again; the message about a second memo with the text from another device, with the list in front, after an unlock and after a sync by hand. **App lock:** updating from 0.16.7 with the lock on, where the memos and the sign-in stayed; turning the lock off and on again with a restart after each, also with Cancel and Back tapped while it was being saved; and typing four digits, turning the phone and finishing the PIN, in Dutch and German with large text. **Looks:** the list, the editor, the account page and the settings in the light theme and with large and the largest text, and the first page in Dutch, German and French. At the largest size, three long texts in the settings end in dots. It opened in 0.25 seconds, as before. **Only in automatic tests:** who can see a memo changed elsewhere after a lost answer, and the phone's secure storage not answering while the lock is turned off. **Not tried:** a real Memos server, the fingerprint, and settings that can't be read.

### Fixed
- **A change no longer fails because the server closed an idle connection.** Many servers close a connection after a few seconds without a request. The next change could then be sent on it and never arrive, and stayed waiting with an error until the next try, because a change must never be sent twice. Every change now gets a new connection, and still goes out once.
- **A memo with photos that was deleted on another device while you changed it here is sent again.** The server deletes the photos with the memo and then refused your version, because it named them, so it stayed on your phone with an error. Photos with a copy on this phone are now sent again too. One without a copy is gone with the deleted memo.
- When the answer to a new memo got lost and only who can see it was changed on another device, your next change to it no longer leaves a second memo with the same text.
- Known: a photo that another device took out of a memo while you changed the text here can come back, when the server refuses your change and this phone still has a copy of the photo.
- When the phone's secure storage doesn't answer for a moment while you turn the lock off, the lock stays on. Before, a sign-in could be left behind that could never be opened again. This was found by reading the code, never seen.
- Turning the lock off is refused when the app locks at that same moment.
- Back and Cancel no longer leave a PIN page while your PIN is being checked or saved. The page says "Saving…" meanwhile.
- The PIN keys no longer move when a longer message comes or goes.
- The message when "Forgot PIN?" couldn't delete everything is short enough to be read whole.
- "Not known if it was done" now comes first in the message after a change without an answer, so that it isn't cut off.
- After a wrong PIN, some of the keys you had pressed lost their background.

### Changed
- **Turning on fingerprint unlock asks for your PIN first.** That way nobody can add their own finger while the app happens to be open. If it is on already, nothing changes.
- When a second memo with the text from another device is made while your change is sent, MemoCtrl now says so in the list.

## v0.16.7 (2026-12-26)

Checked before this release was published, on a Samsung Galaxy S9 with a made-up Memos server on a computer, in test copies shrunk like the released one that could reach nothing else, and without a crash. **By tapping and typing:** updating from 0.16.6 with the app lock on and a change still waiting kept the PIN and the memos, and the change was sent afterwards as one memo; the lock was turned off and on again with a restart after each. A memo whose text was changed on another device before it was saved here: your text stayed in it and the other one became a second memo, with autosave on and off, after a tick in a task list, and with a change that the app lock had kept aside. When a sync brought the other text in while the memo was open for editing, MemoCtrl also said so. A memo made private elsewhere stayed private after a small change here. The server saving without answering while typing went on, with a restart in between: one memo with all the text. Typing for a minute with autosave: no second memo. **With test commands:** after a change without a connection and a restart, a photo taken out here stayed out, a photo added elsewhere stayed in, a memo changed in two places kept its photos, one of them not sent yet, and a memo that was only pinned elsewhere got no second one. A memo deleted here came back with the text from the other device. The other device was played by commands to the server. **Not tried:** a real Memos server, older kinds of Memos servers (0.x) and the fingerprint.

### Fixed
- **A change made on another device no longer disappears.** When you save a memo that was changed elsewhere meanwhile, your text stays in it and the other text becomes a second memo. MemoCtrl says so when the other text reaches this phone while you're editing; when it only turns up as your change is sent, you find the second memo in the list. Before, your text could go over the other one, because this phone hadn't seen it yet. MemoCtrl now asks the server first.
- Photos and files that another device added to a memo stay in it when you save.
- A memo that you delete here comes back when its text was changed on another device and this phone hadn't seen that yet.
- A memo that another device made private, or visible to fewer people, stays that way when you change its text here. When both devices changed who can see it, the stricter choice stays.
- Photos and files that you take out of a memo stay out, also when another device changed the memo meanwhile.
- Known: a change that was still waiting to be sent when you updated MemoCtrl can leave a second memo with the older text, when the memo was also changed on another device.

### Changed
- When a sync finds a memo that was changed in two places, your text now stays in the memo, with its photos, and the text from the server becomes the second one. It was the other way round.

## v0.16.6 (2026-12-26)

Checked before this release was published, on a Samsung Galaxy S9 with a made-up Memos server on a computer, in test copies shrunk like the released ones that could reach nothing else, and without a crash. **By tapping:** updating from 0.16.5 with the app lock on kept the memos, and the lock was turned off and on again with a restart after each. Typing in a memo while the server sent an empty list: it was saved as usual. Typing while the memo was really deleted: the text became a new memo and MemoCtrl said so, with autosave on and off, and also when the app was locked with the change not saved yet. Exporting over an existing ZIP file: a good export replaced it. After Cancel halfway, and when the server didn't give the attached files, the existing file was still exactly the same and MemoCtrl said so. A new file made without those attached files said that two were missing. **With test commands:** the syncs. With an empty list, a web page in place of a list and a list that was too short, this version kept every memo (0.16.5, given the empty one, removed them), and a waiting change and a waiting deletion reached the server afterwards. An unsent photo in a memo changed in two places was lost in 0.16.5 and sent by this version. A photo that the server already had, in a memo changed in two places without a connection, stayed with both memos, and taking it out of one left it in the other. **Only in automatic tests:** too little space for the ZIP file. **Not tried:** a real Memos server and a real fingerprint. Known, also in 0.16.5: a change that is sent straight away goes over one that another device made a moment earlier and that this phone hasn't seen yet.

### Fixed
- **A list from the server that is empty or too short no longer clears memos from your phone.** A server that is just starting, or a proxy in between, can answer with nothing or with a part. MemoCtrl took every memo that wasn't in it for deleted, until the next sync. Now it asks for each missing memo by itself, and only removes the ones that Memos says are gone. When it can't ask, they stay and the sync says so.
- **What you're typing stays when its memo is deleted meanwhile,** on another device for example. MemoCtrl couldn't save it any more, and could close when you left the editor. Your text now becomes a new memo, and MemoCtrl says so. With autosave off, changes that the app lock kept aside become a new memo too.
- A memo you deleted, or changed, while the list was too short: the deletion was forgotten and the memo came back, or the change was made as a second memo. Both now wait until the server has them.
- **A photo that wasn't sent yet is no longer lost when a memo was changed in two places.** MemoCtrl keeps your version as a copy, but the photo's file was deleted with the other version. A file now stays as long as one of the two memos has it.
- **An export no longer costs you an earlier ZIP file.** If you picked an existing file to replace, it was emptied at once: Cancel, a full phone or another error then deleted it, and with the server away it was replaced by one without the photos and files that are only there. MemoCtrl now finishes the new ZIP file first. When attached files can't be fetched, or there isn't enough space, your earlier file stays and MemoCtrl says so.
- Not solved yet: when you changed a memo with photos that was deleted on another device, the server can refuse your version because the photos went too. The memo then stays on your phone, waiting, with the error.

## v0.16.5 (2026-12-25)

Checked before this release was published, on a Samsung Galaxy S9 with test builds shrunk like the released ones, made-up memos kept on the phone only, and without a crash. By tapping: importing a ZIP file in which one of three memos and one attached file were missing, where 0.16.4 only said "2 memos" and this version also says that 2 are skipped, and brought the two memos in; updating from 0.16.4 with the app lock on, where the memos stayed; turning the lock off and on again; and, with stand-ins for a PIN whose key the phone lost and for the fingerprint, the way back in with the fingerprint and a new PIN, with the memos still there. **Only read in the code:** that a settings file waits for your settings when Android closed MemoCtrl behind the file page. **Not tried:** a real fingerprint, and a server with this version.

### Fixed
- **Importing a ZIP file says what it can't bring in.** A memo or attached file that is too big, or not whole in the ZIP file, was left out without a word. The question before the import now says how many there are.
- **A settings file is never made with the standard settings in place of yours.** That could happen when Android had closed MemoCtrl while you picked the file. MemoCtrl now waits until your settings have been read, and makes no file when they can't be.

## v0.16.4 (2026-12-25)

Checked before this release was published, on a Samsung Galaxy S9 with test builds shrunk like the released ones, made-up memos and a stand-in for a Memos server; no crash was logged. The text of deleted memos was searched for in all of MemoCtrl's files. With 0.16.3 it was still there after signing out and after "Forgot PIN?", also after a restart; with this version it was in none of them, and also not after signing out of one account while another stayed. After updating from 0.16.3 without an account, the text left by that version was gone at the first start, that cleaning wasn't done again at the next one, and signing in at the same moment worked. Also tried: updating from 0.16.3 with the app lock on and a memo that wasn't sent yet, which then arrived once, and turning the lock off and on again. **Only in automatic tests:** the cleaning waits while the accounts or settings can't be read, and is tried again after it failed. **Not tried:** a full storage, a real Memos server and a real fingerprint.

### Fixed
- **After signing out and "Forgot PIN?" the text of your memos is really gone from the file.** The memos were deleted, but pieces of their text could stay behind in MemoCtrl's own database file until something else was written over them. No other app could read that file. When that doesn't work after signing out of the last account, MemoCtrl says that something couldn't be deleted; with "Forgot PIN?" the lock stays on. Whoever had already signed out of everything before this version: MemoCtrl cleans the file once by itself, at a start without accounts. If another account is still signed in, the old text of an account you left earlier goes at the next sign-out. While other accounts are left, the memos you signed out of are deleted either way, and the file is cleaned as far as there is room.

## v0.16.3 (2026-12-25)

Checked before this release was published, on a Samsung Galaxy S9 with test builds shrunk like the released ones, made-up memos and a stand-in for a Memos server; no crash was logged. **The last code was checked with:** the update from 0.16.2 with the app lock on and a memo that wasn't sent yet, which then arrived once; turning the lock off and on again; a damaged, empty, cut off or missing database file while a memo was still waiting, where the memo stayed in the kept file and nothing on the server changed; "Forgot PIN?" when deleting fails, where the lock stayed on and a second try deleted everything; "Forgot PIN?" when the saved accounts can't be read; and signing out of the last account. **Checked with earlier builds of this version, not repeated after the last changes:** a lost answer, which gave two memos in 0.16.2 and one now, two memos with the same text, which stay two, a server that doesn't keep the id, and damaged settings. **Not tried:** a real Memos server, a real fingerprint, and a server that sends changes on to another address, which was only tested on a computer.

### Fixed
- **A new memo is no longer made twice when the server's answer gets lost.** The memo could already be on the server, but MemoCtrl didn't know and sent it again. Now MemoCtrl gives every new memo an id of its own and looks for exactly that id before it sends the memo again, so an equal text you wrote somewhere else is never mistaken for it. This works with Memos 0.25.3 and newer. Older servers don't keep such an id: MemoCtrl then says that it doesn't know whether the memo was saved, keeps it, and sends it again at the next sync, so a second one is still possible there. A memo you delete while it isn't known whether it arrived can come back at the next sync, if it had arrived; delete it again then. Doubles you already have stay as they are.
- **The same for attachments,** with Memos 0.25 and newer.
- **Comments, reactions and other changes are sent once.** They could be sent a second time by themselves when the connection broke. When MemoCtrl doesn't know whether the server carried something out, it says so.
- Deleting something that was already gone from the server counts as deleted.
- **A web page is no longer taken for the answer to a change.** When something in between, such as the sign-in page of a proxy, answered a delete, MemoCtrl took it as done although the server never got it. The same when the server sends a change on to another address.
- Signing out counts once the account is gone from the phone, and only then the server is told. When that can't be saved, you stay signed in and MemoCtrl says so. "Forgot PIN?" leaves the lock on when something couldn't be deleted, and trying again deletes what was left, also when MemoCtrl no longer knows which accounts there were.
- Turning the app lock off only counts once that is saved. When it can't be, the lock stays on, your PIN keeps working and MemoCtrl says so.
- **Memos that can't be read are no longer thrown away.** When the file with the memos on the phone was damaged, Android deleted it and MemoCtrl started empty, without a word; memos and changes that weren't on the server yet were gone. Now nothing is deleted. MemoCtrl says that the memos can't be read, keeps a copy of the damaged file and doesn't sync. Only when you choose "Start with a new file" does it begin again: your memos come back from the server, and the damaged file stays in the app under another name. MemoCtrl can't show what is in that file. "Forgot PIN?" and signing out of the last account delete it too, and say so first.
- **The same for the settings and your saved accounts.** MemoCtrl keeps a second copy of the accounts, with the logins encrypted as before, and uses it when the first can't be read. If the settings can't be read it says so, with "Try again" and the choice to start with new ones. The damaged file is kept.

## v0.16.2 (2026-12-24)

Checked before this release was published, on a Samsung Galaxy S9 with made-up memos and a stand-in server for Memos 0.21: text shared from another app, a new memo and a changed one, with Autosave off and on, turned on the side and back halfway through writing. Also updating from 0.16.1 with the lock on, a login and a memo that wasn't sent yet.

### Fixed
- **Turning the phone keeps what you're writing.** The editor started again when the phone was turned on its side or back. Text shared from another app was gone then, unless Autosave was on; with Autosave on, a new memo went on in an empty editor, and typing on made a second memo. The cursor and who can see a new memo were forgotten too. Now the page simply stays, and so does the keyboard.

## v0.16.1 (2026-12-24)

Checked before this release was published, with test builds on a Samsung Galaxy S9, made-up memos and a made-up failure of the secure key: updating from 0.15.5 and 0.16.0 with the lock on; the key failing at every use, or always busy until the phone restarts; ending the app while a new PIN was being saved, before and after the switch; typing wrong PINs; the reset, ended halfway; a saved login that can't be opened, with an unsent memo, an unsent edit and a memo that is only on the phone, then signing in again to a stand-in server for Memos 0.21; and the new pages in four languages, light and dark, with large text and with the phone on its side. The server login was only tested with a stand-in for Memos 0.21, not with a real server or a newer version. **Nothing of this was seen on a phone with a separate security chip (StrongBox), with a real fingerprint or with a real screen lock:** the S9 has no such chip and neither of the two set up, so a stand-in answered for them. After the last small change, to how a new PIN is saved, these were repeated: the update from 0.16.0, wrong PINs, a PIN change, the lost key with and without the fingerprint, and the unsent memo; the others were seen just before it.

### Fixed
- **"Wrong PIN" for the right PIN after a phone update.** The PIN is checked with a key in the phone's secure hardware, and after a system update some phones can't use that key any more. MemoCtrl now asks the hardware itself. If the key is lost, the lock screen says so, your fingerprint opens it, and you choose a PIN again; memos stay. Without a fingerprint, the phone's screen lock lets you reset the lock and keep the memos. If the secure storage only didn't answer, it says that instead, and it doesn't count as a wrong try.
- **When the saved server login can't be opened any more, your memos stay in sight.** You can go on reading and writing, and MemoCtrl asks you to sign in again. Memos and changes that weren't synced yet stay on the phone and are synced after that.
- After a fingerprint was added on the phone, fingerprint unlock turns itself off once the PIN has opened the app, instead of saying so at every lock. Turn it on again in Settings.
- With the phone on its side, the PIN digits are next to the dots instead of below the edge of the screen.

### Security
- New keys are no longer made in the separate security chip but in the phone's ordinary secure hardware, and a key that still works moves over by itself at the next unlock. This gives up some protection against someone who takes the phone apart, for keys that survive a phone update.
- The PIN's key is only replaced after the new copy was read back and opened, and nothing is deleted before that.

## v0.16.0 (2026-12-23)

Checked before this release was published, with test builds on a Samsung Galaxy S9 and made-up memos: updating from 0.15.5 with the app lock on keeps the memos and a change that was typed but not saved; coming back after unlocking with the PIN to the list, a long memo, Explore, Search and the editor, also when Android had ended the app meanwhile; a share while locked and while a memo was being edited; a memo deleted meanwhile; and turning the lock off with a draft. Not tried: unlocking with a fingerprint, comments and the page of a memo someone shared (they need Memos 0.27 or newer; the test server was a stand-in for 0.21), and tablets.

### Added
- **After unlocking you're back where you were:** the same page, the same place in it, and what you were typing. While MemoCtrl is locked, nothing of that page is on screen, and what it remembers is encrypted with the app lock's key. After an update it starts on the first page, and a share that came in while it was locked opens the editor.

### Fixed
- **A share that arrived while a memo was open in the editor was lost.** It now gets an editor of its own, and what you were writing is there again when you close it.

### Security
- **With the app lock on, drafts and unsaved changes are encrypted with the lock's key.** Until now they were readable in the app's private storage. The memos themselves are stored there as before: only drafts are now encrypted.

## v0.15.5 (2026-12-23)

Checked before this release was published, with test builds on a Samsung Galaxy S9 and two Memos servers with made-up notes: updating from 0.15.4 with the app lock on keeps the sign-in and the notes, and tapping the active Memos, Explore or Tags tab goes back to the top (Search was too short to scroll). Signing in, comments and signing out were tried on Memos 26.11.3. The message about a kept sign-in was seen with Memos 0.28 behind a stand-in that keeps it every time.

### Fixed
- **Tap the tab you're on to go back to the top** of its page, in the bar at the bottom and in the side rail in landscape. Until now that did nothing.
- **Signing out says so when your server keeps the sign-in.** Some Memos versions before 0.30 can go on accepting MemoCtrl's access token after it was ended. MemoCtrl now checks, and tells you to delete it on your server's website.
- **Memos 26.10 and 26.11 no longer give the "newer server" question.** They were already working; MemoCtrl now counts them as supported.

## v0.15.4 (2026-12-21)

No change to the app itself.

### Security
- **Releases are now really signed with APK Signature Scheme v3 as well as v2**, with the same key: updates install as before. The notes of 0.15.3 said so already, but that build was still signed with v2 only.
- Every release build is now checked for new permissions, for libraries with known vulnerabilities, and for leftover logging.

## v0.15.3 (2026-12-18)

Checked on a test phone (Galaxy S9, Android 16) against a real Memos 0.31 server on a computer, updating from 0.15.2 with an account signed in.

### Fixed
- **Writing a comment: the field no longer disappears behind the keyboard.** On a memo's page the comment field and its Send button stayed under the keyboard, so you typed without seeing it. The page now ends above the keyboard.
- **Comments on Memos 26.11 and newer** work again (they answered "not found"), and comments no longer show up as memos of their own in the timeline.
- Links and #tags keep the right colour after switching between light and dark.
- Screen readers say "New memo" for the New memo button.
- Single-line texts end in an ellipsis instead of being cut off.

### Security
- **Plain `http://` is only accepted for a Memos server on your own network or VPN.** A new sign-in to a server on the internet needs `https://`, and MemoCtrl says so. An account you already have keeps working, with a clearer warning on the You page.
- The keyboard is asked not to learn from what you type in MemoCtrl, memos included. Words it already knows are still suggested.
- Releases are signed with APK Signature Scheme v3 as well as v2, with the same key: updates install as before.

## v0.15.2 (2026-12-16)

Checked on a phone (Android 17): the first-run setup screen at large text and display size and in landscape. Without a test server for it, the rest was checked against the code and with the unit tests, not on the phone.

### Fixed
- **Large lists load on every server.** Answers bigger than a few kilobytes (a long memo list, many tags) were read on the app's main thread, which Android can end with "NetworkOnMainThreadException"; every answer is now read in the background. (The same mistake was found and confirmed on a phone in ImmichCtrl.)
- **No "save password?" prompts for the access token.** Other apps' autofill services are no longer offered a Memos access token to save as if it were a login.
- **A notification, shortcut or link works after Android closed the app in the background.** Opening MemoCtrl that way after Android had ended it to free memory could ignore what it was opened for; an intent the app already handled is never taken twice.
- **Large text and display size: every tab fits.** The selected tab's label now gives way (it is left out when it doesn't fit whole) instead of pushing the last tab out of the bar; the bar no longer adds a second side margin. The tab keeps its name for TalkBack.
- **Settings switches show their whole explanation** instead of cutting it after three lines.
- **Empty and error messages stay clear of the tab bar** and scroll when they don't fit (large text, landscape).
- **Landscape: nothing sits under the navigation buttons or the camera cutout.** The background still runs edge to edge.

### Documentation
- README: MemoCtrl bundles no fonts (it uses your phone's), so the font licence note and the unused licence files are gone.

## v0.15.1 (2026-12-15)

Built and checked by CI only: nothing in this release had been run on a phone when it was published.

### Changed
- **The floating tab bar sits lower.** It is now 12 dp above the navigation bar instead of 28 dp, so it sits closer to the bottom edge and covers less of the screen. Everything that floats above it (buttons and pop-up messages) and the room left at the end of lists move down with it, so the gaps stay the same.

### Documentation
- README: the Ctrl series table now lists DiagCtrl, the new offline phone test and report app. Docs only; the app itself is unchanged.
- README: the Ctrl series table now lists AuthCtrl, the new offline two-factor authenticator (TOTP, HOTP, Steam, Yandex and mOTP codes in an encrypted vault, with Aegis-compatible backups). Docs only; the app itself is unchanged.

## v0.15.0 (2026-12-04)

Built and checked by CI only: nothing in this release had been run on a phone when it was published.

### New
- **A hidden easter egg.** A memo that is just "42" shows what it is the answer to.

### Changed
- **System fonts only.** The app no longer bundles its own fonts: numbers, IDs and other fixed-width text now use your phone's built-in monospace font, and everything else uses the system font as before. The app is a little smaller too.

## v0.14.0 (2026-12-04)

Built and checked by CI only: nothing in this release had been run on a phone when it was published.

### Changed
- **New look: Ctrl Tonal.** The background glows are gone. Every screen is built from deep, dark tones in one colour family (soft light ones in light mode), with cards as solid rounded blocks one tone above the background instead of glass.
- **Colours follow your wallpaper.** With "Colour from wallpaper" on (the default), the background, cards, text tones and accent all come from your wallpaper. Turn it off in Settings and the same tones are worked out from the app's own colour instead.
- **Buttons and the selected tab** use the accent: main buttons are filled with it, and the selected tab sits on a soft pill of a deeper accent tone instead of a white (or black) pill.
- **Stronger blur** on the floating tab bar: what scrolls under it is blurred more, and the bar is more see-through. "Reduce transparency" in Settings still makes it solid.
- **Switches** are one solid accent colour when on (no more two-colour gradient).

## v0.13.0 (2026-12-03)

Built and checked by CI only: nothing in this release had been run on a phone when it was published.

### New
- **New look: Ctrl Island.** Cards and settings lists now sit in frosted-glass islands with rounded corners and a thin edge, over a true-black (or light) background with soft glows in two colours. Text inside cards keeps clear of the edges.
- **New app icon.** A drawn sticky note on a tile that follows your phone's theme: light in light mode, dark graphite in dark mode. With themed icons turned on, it takes your system colours like the other icons.
- **Reduce transparency** (Settings): turns the glass into solid panels and switches off the blur, if you find it easier to read or want to save a little battery.

### Changed
- **Colours from your wallpaper are now on by default.** The accent and the second glow colour come from your wallpaper (Material You). To keep the app's own pink, turn off "Colour from wallpaper" in Settings; if you had turned it off before, it stays off.
- **Switches** run from the accent into the second colour when on, the knob is white and springs across, and the phone gives a light tick when you flip one.
- **Tab bar**: the floating tab bar is frosted glass that blurs whatever scrolls under it, and the selected tab is a soft tint of the accent instead of a solid white (or black) pill.

## v0.12.2 (2026-12-03)

Built and checked by CI only: nothing in this release had been run on a phone when it was published.

### Fixed

- **Text and icons are readable again.** The previous version made screen backgrounds see-through to show the glow, and on those screens text and icons without their own colour, such as screen titles, list names and top-bar icons, fell back to black on the dark background. They use the theme's text colour again.
- **No more bright blocks in lists.** Every row drew its glow past its own edges, so the rows stacked their glow on top of each other and the top of a list showed a bright, hard-edged block of colour. Each row now draws only its own part of the glow, so the glow looks the same as on the rest of the screen.

## v0.12.1 (2026-12-02)

Built and checked by CI only: nothing in this release had been run on a phone when it was published.

### Fixed

- **The glow on every screen.** Screens, top bars, tab rows and the lock screen used to paint a plain background over the accent glow, so it only showed on some screens, or only behind the status bar. They now draw the same glow, lined up with the rest of the app, so it looks the same everywhere and nothing shows through when a list scrolls under a top bar.
- **A softer status bar over pictures.** The layer behind the clock is now slightly see-through (92%), so over a backdrop or artwork it reads as a soft shade rather than a solid band, while text that scrolls under it stays hidden.

## v0.12.0 (2026-12-02)

Built and checked by CI only: nothing in this release had been run on a phone when it was published.

### Changed

- **The Pulse ring on the main screen.** The stats on the Tags tab open with your number of memos inside a glowing ring.
- **The status bar follows the theme.** The strip behind the clock and icons now shows the app's soft accent glow over its background instead of plain black (or white), and lists scroll softly under it instead of stopping at a hard edge.

## v0.11.0 (2026-12-02)

Built and checked by CI only: nothing in this release had been run on a phone when it was published.

### Changed

- **Your phone's own font.** All text now uses your phone's system font (Roboto, or the font your phone maker uses) instead of the bundled Instrument Sans, so the app matches the rest of your phone. Numbers and code keep JetBrains Mono. The app is a little smaller because it no longer carries its own font.
- **A floating tab bar.** The tab bar at the bottom is now a rounded pill only as wide as its tabs, centred, slightly see-through with a soft shadow and no outline. The selected tab is a round white pill (black in light mode) with its name; the others show just their icon.
- **A smaller tab title.** Each tab's title is now 24-point semibold instead of the big bold heading, and sits right under "MemoCtrl", so lists start higher on the screen.
- **Icons in small tiles.** Icons in lists and settings sit in small rounded grey tiles, and grey icons are drawn in the text colour so they're easier to see.

## v0.10.1 (2026-12-02)

Built and checked by CI only: not yet run on a phone when it was published.

### Fixed

- **"Colour from wallpaper" now reaches every control.** With the switch on, standard controls such as loading spinners, text cursors and selections, sliders and date or time pickers also take your wallpaper's colour instead of staying in MemoCtrl's own colour.

## v0.10.0 (2026-12-02)

Built and checked by CI only: nothing in this release had been run on a phone when it was published.

### New

- **Colour from wallpaper.** A new switch in Settings, "Colour from wallpaper", lets MemoCtrl use your wallpaper's colour (Material You) as its accent instead of its own, for the glow, switches, highlights and anything else in the accent colour. It's off by default; black, white and the rest of the look stay the same.

### Changed

- **No more boxes.** Lists, settings groups, cards and stat tiles no longer sit in grey boxes: everything is straight on the background, separated by spacing and thin lines, like AdCtrl.
- **The big card at the top is no longer a coloured box.** Its big number and text now sit straight on the background in white (black in light mode), with the accent kept for highlights.
- **A simpler header.** The top of each tab shows "MemoCtrl" small and grey instead of the capitalised wordmark.
- **Main buttons are white pills** (black in light mode), like in the other Ctrl apps.

## v0.9.0 (2026-12-02)

Built and checked by CI only: nothing in this release had been run on a phone when it was published.

### Changed

- **A new look: Pulse.** MemoCtrl gets the calmer, more modern design that AdCtrl got first, replacing the violet "Signal" look. Dark mode is now pure black with deeper, borderless cards; light mode is a soft cool white. Dark or light still follows your phone.
- **A colour of its own.** MemoCtrl's accent is now pink instead of violet, so each Ctrl app is easy to tell apart while they all share the same look.
- **A soft glow.** A faint pink glow sits behind the top of the screen.
- **The selected tab is a white pill** (black in light mode) in the tab bar, instead of a violet one.
- **Main buttons are white pills** (black in light mode) instead of violet rounded rectangles.
- **Rounder controls.** Switches, chips, small buttons and the profile picture are now fully round.
- **A new font.** Text uses Instrument Sans instead of Space Grotesk, and small labels use it too instead of a monospaced font, so the app reads more calmly. Section names are no longer in capitals.
- **Cards no longer have outlines**; they stand out from the background by their colour alone.

## v0.8.2 (2026-11-22)

Built and checked by CI only: nothing in this release had been run on a phone when it was published.

### Fixed

- **Exporting or importing memos as a ZIP file no longer stops halfway when you leave Settings or the app locks.** Before, pressing back, or the app lock covering the screen, cancelled the job: an export left a cut-off .zip file where you saved it without any message, and an import stopped after some memos with no summary. Now both keep going in the background until they're done, and the result ("Exported … memos", "Imported … memos", or what went wrong) is waiting in **Settings > Memos as a file** when you come back. If you tap **Cancel** during an export, or it fails, the unfinished ZIP file is deleted (if that isn't possible, you're told the file is incomplete). Cancelling an import says how many memos were already added; those stay. The question "Import these memos?" also stays until you answer it, and is dropped if you switched to another account in the meantime. The settings file (**Settings > Settings as a file**) is saved and applied in the background the same way.
- **The Places map can be moved and zoomed again after rotating the phone.** After rotating, unfolding, or a sync or live update that added or removed a memo with a location, dragging and pinching the map did nothing any more (tapping dots still worked). It now keeps responding.
- **Leftover files from a ZIP import are cleaned up.** When the import question was left open, or the app was closed during reading or importing, the unpacked files (up to a few GB) stayed in MemoCtrl's cache until Android cleared it. They are now deleted every time the app starts.
- **Importing a ZIP of plain text files is much faster with many memos.** Checking whether a memo is already there no longer compares every file with every memo one by one.

### Changed

- **Exported ZIP files keep links to other websites as links.** An attachment that is only a link to another website (not a file on your Memos server) used to be downloaded from that website during the export, which contacted it without asking, even with **Load pictures from other websites** off. The export now writes such an attachment as its link (`externalLink`, as the Memos export format allows) instead of a file, and only downloads files from your own server. Importing such a ZIP in MemoCtrl skips these link-only attachments, as before.

### Removed

- **"Use current location" and the location permission.** The location dialog in the editor no longer has the **Use current location** button, and MemoCtrl no longer asks for, or has, the location permission (precise or approximate); it can't see where your phone is. You can still type a place name and coordinates for a memo, and locations memos already have are kept, synced and still shown on the **Places** map.

### Security

- **"Forgot PIN?" now asks for your phone's own screen lock first.** Before, anyone holding your unlocked phone could tap "Forgot PIN?" on MemoCtrl's lock screen and reset it. Now, if your phone has a screen lock (PIN, pattern, password, or a strong fingerprint), MemoCtrl asks for it before it signs out of anything or deletes anything; cancelling leaves everything as it was. The dialog says so. If your phone has no screen lock, it works as before (you only confirm the dialog). It also stops a ZIP export or import that is still running.

## v0.8.1 (2026-11-21)

Built and checked by CI only: nothing in this release had been run on a phone when it was published.

### Fixed

- **Default visibility under your server in Settings now reads properly in every language.** It took the visibility's name and lowercased it into a sentence, giving "New memos are signed-in users by default" in English and broken wording such as "Neue Memos sind standardmäßig angemeldete nutzer" in German. Each visibility now has its own full sentence in English, Dutch, French and German ("New memos are visible to signed-in users by default", "Neue Memos sind standardmäßig für angemeldete Nutzer sichtbar").
- **English: the "sync failed" message lost its blank line.** The explanation under a failed sync's error was written with real line breaks in the text file, which Android turns into a single space, so the error and "Your changes are kept on this phone…" ran together on one line. It now has the blank line between them, as Dutch, French and German already had.

## v0.8.0 (2026-11-21)

Built and checked by CI only: nothing in this release had been run on a phone when it was published.

### New

- **MemoCtrl in French and German, following the phone's language.** Next to English and Dutch, every screen, message and notification of MemoCtrl now also exists in French and German, so all three Belgian languages are covered. Android picks the language from the phone's settings, and the app's own language setting in Android (Settings > Apps > MemoCtrl > Language) now offers English, Dutch, French and German. Translated by Claude and checked by script (every string present, placeholders identical); not yet reviewed by a native speaker or run on a phone.

## v0.7.0 (2026-11-21)

Built and checked by CI only: nothing in this release had been run on a phone when it was published.

### New

- **Comments and reactions.** Open a memo that is on your server and scroll past its text: you see who reacted with what, can add or take back your own reaction (the emoji your server offers), read the comments and write one. This works for your own memos and for memos others shared. It needs Memos 0.27 or newer and a connection, because comments and reactions are only kept on the server; offline you get a short note and a Retry button instead. Archived memos can't be commented on (the server refuses that). Built by CI only; not yet run on a phone.
- **Linked memos and backlinks.** The same place shows which memos this memo links to (arrow pointing right) and which memos link to it (arrow pointing left). Tap one to open it. On your own memos, **Link a memo** lets you search your memos and add a link, and the × next to a link removes it. Memos 0.27 or newer.
- **Shared memos open in full.** Tapping a memo in Explore opens it on its own screen with its pictures, files, comments and reactions, and buttons to copy its text or share its link (Memos 0.27 or newer).
- **Ticking tasks in a shared memo.** Memos only lets the author of a memo and administrators change it. So in Explore and on a shared memo's screen the task boxes can be ticked when the memo is yours or you are an administrator of the server, and the change is saved to the server. For everyone else the boxes now show greyed out as read-only, with a line that says why, instead of looking like boxes that do nothing when tapped.
- **Link previews through the server.** When you open a memo, the first three web links in it get a small card with the page's title and description. Your Memos server looks the pages up (Memos 0.29 or newer); your phone never contacts those websites. The page's picture is only shown when **Load pictures from other websites** is on, because that picture does come from the other website. Turn previews off under **Settings > Sync > Link previews**.
- **Live updates.** While MemoCtrl is open and unlocked it stays connected to your server's event stream (Memos 0.27 or newer) and syncs the moment a memo, comment or reaction changes somewhere else. Nothing extra runs in the background: the connection closes when you leave the app. Turn it off under **Settings > Sync > Live updates**. If your reverse proxy doesn't pass the event stream through, MemoCtrl simply keeps syncing the way it did.

- **Saved views (Memos shortcuts).** Your profile picture › **Saved views** lists the named filters Memos keeps on the server: "shortcuts" on Memos 0.27 to 0.30, "views" on 0.31. They are the same ones the Memos website shows. Tap one to see your memos that match (the server works that out, a page at a time); **+** adds one with a name and a filter in Memos' own filter language (the server checks the filter and its answer is shown if it's wrong); hold a view to change or delete it. Needs a connection.
- **Calendar.** Your profile picture › **Calendar** shows a month at a time with the number of memos you wrote on each day; tap a day to read its memos. It uses the memos on the phone, so it also works offline and without a server. The week starts on the day your phone's language uses.
- **Places: a map of memos with a location.** Your profile picture › **Places** shows every memo that has a location as a dot; tap a dot to see the memo, drag to move and pinch to zoom. The map pictures come from openstreetmap.org and are **off until you turn them on** with the map button (you're told first that the website then sees which areas you look at). Until then the dots are drawn in the right places on an empty background. Your memos are never sent to OpenStreetMap.
- **Voice memos.** The editor has a microphone button: it records with the phone's own recorder (AAC sound in an .m4a file) and attaches the recording to the memo like any other file, so it syncs to your server. Sound attachments now play right in the memo when you tap them (tap again to stop; hold to open in another app). Recording stops when you leave the app, and you can still attach what was recorded. **New permission: Microphone**, asked the first time you tap the button and only used while the "Recording" dialog is open.
- **Export and import memos as a ZIP file** (**Settings > Memos as a file**). The export holds every memo of the account, archived ones too, with dates, visibility, pins, locations and attached files, in the Memos Export Format that Memos 0.31 itself uses, so the Memos website can import it. It is written on the phone, so it works with every server version and without a server; attachments that are only on the server are downloaded for it. The import reads that format, or any ZIP of Markdown or text files (one memo per file), shows how many memos it would add and how many are already there, and only adds new memos after you confirm; nothing you have is changed. Imported memos sync to your server like anything you write. Comments in an export are skipped (only the server can create them). The ZIP is not encrypted.
- **Export and import settings** (**Settings > Settings as a file**). A small file with MemoCtrl's settings only: no account, server address, access token, PIN, client certificate or memo. Importing shows every setting that would change, old and new value, and asks first. A settings file never touches the app lock or its timing, and can only turn **Hide in screenshots** and **Hide in recent apps** on, never off.

- **MemoCtrl in Dutch.** The whole app is translated into Dutch (Belgian Dutch, informal). It follows your phone's language: with the phone in Dutch the app is Dutch, otherwise English. There is no language setting in the app. Names such as Memos and Markdown, and what your server itself answers, stay as they are.

## v0.6.0 (2026-11-21)

Built and checked by CI only: nothing in this release had been run on a phone when it was published. It is the first release built with the new build tools (Android Gradle Plugin 9, stricter code shrinking), so update over your installed version and check that your data and settings are still there.

### Fixed

- **Fixed before release: the app would have crashed at start with the new build tools.** MemoCtrl uses WorkManager for its background work, and WorkManager stores its jobs in a small Room database that is created by name when the app starts. The shrinker (R8) in Android Gradle Plugin 9 is stricter than the old one and removed the constructor that needs, which makes the app stop right at launch (a known problem with Room 2.6.1 under Android Gradle Plugin 9). A keep rule for that constructor, the same one newer Room versions ship themselves, is now in `app/proguard-rules.pro`. No released version was affected: the new build tools have not been in any release. Built by CI only; not yet run on a phone.

### Changed

- **A sync writes to the phone's storage in groups instead of once per memo.** Until now, every memo a sync took over from the server, and every memo it found unchanged, was its own commit to storage (one per memo, plus one per attachment). Now the server's memos are merged 50 at a time: for each group, everything that only needs the phone's own database is read and written on one background thread and committed together. Memos that need the server during a sync (one you changed that has to be uploaded, one you deleted that has to be deleted there, one changed on both sides) are handled right after their group, one at a time, exactly as before, and each is read again right before its request. The rules for what wins are unchanged: a memo you edited while the sync was running is still never overwritten (the same "only if nobody wrote this memo since I read it" check per memo), and a memo changed on both sides still keeps your version as a new memo. A memo's row and its attachments are now also saved together rather than one after the other. If a sync stops halfway, what it had already written is kept, as before.
- **A memo that is already the same on the phone and on the server is no longer written again on every sync.** Each sync used to rewrite the row of every unchanged memo with the values it already had. Now nothing is written for such a memo, so a sync in which nothing changed no longer makes the timeline, the archive and the other lists reload.
- **The lists reload once for a whole sync's worth of server changes, not again and again while it runs.** The timeline, the archive, Search and the tag screens used to be told about every single row a sync wrote and could reload the whole memo table several times during one sync. Now they are told once when the merge is done (and before the sync waits for the server for one of your own changes, so what's merged so far shows up then). Your own edits, new memos, deletes and attachments show up exactly as fast as before.
- **The last step of a sync reads fewer memos again.** After merging the server's list, a sync checked every memo on the phone once more, one database read per memo. It now only reads again the memos that step can do something with (not on the server's list any more, deleted here, or still waiting to be uploaded); for all others the result was always "nothing to do".
- **The app's network client is set up when it is first needed, not while the app starts.** Preparing secure connections (loading the phone's trusted certificates and the optional client certificate support) used to happen on the main thread every time MemoCtrl started, also when it was only started for a background sync. It now happens the first time something talks to a server, which is on a background thread when the app opens your saved account. A "Use without a server" account doesn't set it up at all until a memo shows a picture from the internet. Requests, the rules for where your access token is sent, and the client certificate are unchanged.
- **Search looks through your memos in the background.** The text of every memo (and of every archived memo, when that setting is on) was checked on the main thread after each pause in typing, which makes typing stutter with thousands of memos. It now happens on a background thread. What matches is exactly the same. The only thing you can notice: the results appear a moment after you stop typing instead of in the same instant, and until they are there the previous results (or, for the first search, an empty area) stay on screen.
- **Newer build tools and libraries; nothing changes in how MemoCtrl looks or works.** MemoCtrl is now built with the current stable toolchain: Android Gradle Plugin 8.11.1 → 9.5.1, Gradle 8.14.3 → 9.9.2, Kotlin 2.2.0 → 2.4.21 (with its Compose and serialization compiler plugins) and Compose BOM 2025.07.00 → 2026.09.00 (Compose 1.12.1, Material 3 1.4.0). The libraries move to the versions the newest Ctrl apps use: activity-compose 1.10.1 → 1.13.0, core-ktx 1.16.0 → 1.18.0, lifecycle 2.9.1 → 2.10.0, navigation-compose 2.9.1 → 2.9.8, datastore-preferences 1.1.7 → 1.3.0, kotlinx-serialization-json 1.9.0 → 1.13.0 and kotlinx-coroutines-android 1.10.2 → 1.11.0. Every other library stays at the version it had. No library was added, and CI still checks that no Google Play services, Firebase, ML Kit, Play Core or Tink is in the app.
- **Compiled against the Android 17 SDK.** Compose 1.12 needs `compileSdk` 37, so that goes from 36 to 37. The Android versions MemoCtrl runs on and targets are unchanged (`minSdk` 35, `targetSdk` 36), so Android treats the app exactly as before.
- **The app is shrunk by a newer R8.** Android Gradle Plugin 9 compiles Kotlin itself (the separate Kotlin Android plugin is gone from the build files) and brings the R8 version that understands Kotlin 2.4. MemoCtrl's own keep rules are unchanged. The newer R8 has stricter defaults than the old one, so the release build needs a check on a phone before the next version is published.
- The checksums Gradle verifies every download against (`gradle/verification-metadata.xml`) were regenerated on CI for the new versions. Built and checked by CI only; not yet run on a phone.

### Security

- **The signing key is no longer available to the build.** Until now the release key and its passwords were present in the same GitHub Actions job that runs Gradle, so any build plugin or library could in principle have read them. The build job now has no secrets at all and produces an unsigned APK. A separate job, which checks out no code and runs no Gradle, signs it with `apksigner`, and then refuses to hand it on unless it is signed by exactly the certificate published in SECURITY.md and README.md and its contents are identical to what the build job made. Releases are signed with the same key and the same signature scheme (v2) as before, so updates install as usual. The app itself is unchanged by this. The release step of the new workflow has not run yet for MemoCtrl: it runs for the first time with the next version.
- **The build checks that the published fingerprint and the enforced one are the same.** If `build.yml`, SECURITY.md and README.md ever disagree about the signing certificate, the build fails.

### Project

- **Builds no longer use a saved Gradle cache, and the Gradle plugin portal is no longer a plugin source.** Other Ctrl apps had builds fail with "Dependency verification failed ... from repository Gradle Central Plugin Repository", and keep failing until the caches were deleted by hand. The cause (found on DateCtrl): with a restored cache Gradle still fetches the plugin files from Maven Central on every build; when Maven Central can't be reached for a moment, Gradle takes the Kotlin plugin "marker" file from the Gradle plugin portal instead, the portal serves a different file under the same name, verification rightly refuses it, and the failed run then saved that state as the cache for every later run. Now every build and the code scan start from a clean Gradle home (a build takes a minute or two longer), and `settings.gradle.kts` lists only Google's Maven and Maven Central for plugins. Dependency verification itself is unchanged and as strict as before. Nothing in the app changed.

## v0.5.1 (2026-11-20)

Built and checked by CI only: nothing in this release had been run on a phone when it was published.

### Changed

- **MemoCtrl now works out where a Memos server has its API, instead of waiting for "410 Gone".** Memos 26.10 moved its API from `/api/v1/...` to `/api/...`. Memos 26.10 and 26.11 still answer "410 Gone" on the old addresses, which is what MemoCtrl 0.5.0 relies on, but Memos has said that answer will go away, and after that the old addresses simply won't exist (404). MemoCtrl now decides per server, once each time the app starts:
  - **By the Memos version it last saw on that server.** Older than 26.10 (Memos 0.27 to 0.31): `/api/v1/...`, exactly as before, with no extra requests. 26.10 or newer: `/api/...`, after one request without your access token has shown that the server's profile really is there.
  - **By looking, when it has no version to go by** (signing in, for example): it asks for the server's profile on `/api/v1/...`, and if that answers 404 or 410, on `/api/...`, and uses the one that answers with a real profile. Signing in always looks afresh.
  - **As a last resort, when a server changed after that** (you updated Memos while the app was open): a 410 on any request, or a 404 or 410 on the profile check that runs before every sync, makes MemoCtrl look for the profile on the other address and switch if it's there.

  Your access token is never sent to the new `/api/...` addresses before a request without the token has shown that the server's profile is there; `/api/v1/...` stays the default, as it always was. On Memos 0.27 to 0.31 MemoCtrl sends exactly the same requests as before. The choice is kept in memory only; nothing new is saved on the phone. Memos 26.10 and newer are still not officially supported versions: MemoCtrl keeps asking before you continue with them, exactly as before.

## v0.5.0 (2026-11-20)

Built and checked by CI only: nothing in this release had been run on a phone when it was published.

### Removed

- **The home screen widgets are gone.** The **Memos** widget (your latest memos, with its tag, pinned-only and count settings) and the **Memory** widget (a random memo) have been removed, together with the widget settings screen and the code that redrew them after every change and sync. If you had one on your home screen, Android removes it (or shows it as unavailable) after the update. The choices you made for each widget are deleted from the phone the next time MemoCtrl starts. The **New memo** shortcut (long-press the MemoCtrl icon) and **Share to MemoCtrl** are unchanged.

### Changed

- **The timeline scrolls more smoothly.** A memo's Markdown and its #tags are now worked out once and remembered, instead of twice every time the memo scrolls into view. Memos look exactly the same.
- **Tag screens and the Tags tab no longer freeze with many memos.** Picking out a tag's memos and counting your tags now happens in the background; the first time you open them you may briefly see the loading indicator, and after a change the list that's showing stays up until the new one is ready.
- **Saving and syncing memos is lighter on storage.** The memo database now uses SQLite's write-ahead log, so the lists that are being read don't wait for a memo that's being saved, and reading memos looks up the table's columns once per query instead of for every memo. Your memos and the database's tables are unchanged.
- **Sync asks the server for your memos and your archived memos at the same time** instead of one after the other, so a sync finishes sooner. What gets synced is the same.

### Fixed

- **Ready for the Memos 26.10 pre-release's new addresses.** Memos 26.10-rc.1 moved its API from `/api/v1/...` to `/api/...` and answers "410 Gone" on the old addresses. MemoCtrl still talks to `/api/v1/...` first, so nothing changes for Memos 0.27 to 0.31. Only when a server answers 410 Gone, and its profile is really there on the new address, does MemoCtrl send the same request again on `/api/...` and keep using that for this server until the app is restarted. Memos 26.10 is still not an officially supported version: MemoCtrl keeps asking before you continue with it, and this hasn't been tried against a real 26.10 server.

### Security

- **Fewer ways in from other apps.** With the widgets gone, the two widget receivers and the widget settings screen that other apps could reach no longer exist, and neither do the "open this memo" and "edit this memo" requests only the widgets used.

## v0.4.11 (2026-11-13)

### Security

- **Saved logins are protected by the phone's secure chip where it has one.** On a fresh install (or after clearing MemoCtrl's data), the key that encrypts your access tokens is now created in the phone's StrongBox secure element when the phone has one, and in the normal Android Keystore otherwise. If you already use MemoCtrl nothing changes for you: your existing key keeps working and you stay signed in.

### Project

- The Gradle wrapper download is now checked against its published SHA-256 checksum before a build runs.

## v0.4.10 (2026-11-12)

### Changed

- **Slightly smaller download.** The bundled JetBrains Mono font (numbers, readouts and labels) no longer carries the Cyrillic, Vietnamese and maths-alphabet letters MemoCtrl never shows itself, which takes about 0.1 MB off the download and 0.2 MB off the installed app. Everything looks the same; if a name or a log line shown in that font uses one of those scripts, those letters are now drawn with your phone's own font.

## v0.4.9 (2026-11-05)

MemoCtrl now needs Android 15 or newer.

### Changed

- **Needs Android 15 or newer.** Android 13 no longer gets security updates and Android 14's end early 2027, so MemoCtrl now supports Android 15, 16 and 17 only. On older phones the version you have keeps working, but it won't get updates.

## v0.4.8 (2026-11-05)

Password managers work on the sign-in screen again.

### Fixed

- Password managers can fill the sign-in screen (address, username, password or access token) again. 0.4.7 hid it from every app that reads the screen through accessibility, which also blocked password managers that fill that way; now only the lock screen, the PIN screens and "Forgot PIN?" are hidden from them. Other apps' floating windows are still kept off the sign-in screen, and screen readers such as TalkBack keep working everywhere.

## v0.4.7 (2026-11-05)

More protection for the PIN screen and for what other apps hand to MemoCtrl. MemoCtrl works exactly as before.

### Security

- **No floating windows over the PIN screen.** While the lock screen, choosing or changing the app PIN, the sign-in screen or a "can't be undone" confirmation (Forgot PIN, sign out, remove, delete) is showing, other apps' floating windows such as chat heads and "draw over other apps" overlays are hidden, so no app can cover or imitate these screens to trick a tap or watch your PIN. They come back as soon as the screen closes, and other screens aren't affected (Android 12+, no prompt).
- **The PIN and sign-in screens are hidden from apps that read the screen.** On Android 14+, apps that use Android's accessibility features to read other apps' screens can't see the lock, PIN or sign-in screens. Real accessibility tools such as screen readers still work there.
- **Shared pictures must really belong to the app sharing them.** On Android 15+, Android itself now refuses a share to MemoCtrl when the sending app passes along a picture it isn't allowed to open itself, so another app can't use MemoCtrl to get at files it has no access to. Sharing from your gallery, camera or files app works as before.
- **Stricter app shortcuts and links from other apps.** On Android 16+, other apps can only open MemoCtrl with the actions it declares (opening the app, sharing to it, the "New memo" shortcut and the widgets), not with made-up requests aimed directly at its screens.

### Project

- **Checked downloads:** every library and plugin the build downloads is now checked against its recorded SHA-256 checksum, and the build stops if one doesn't match.
- **README:** a "Check a download" note (the APK's SHA-256 in the release notes and `gh attestation verify`), the new permission in the permissions table, and how to update the dependency checksums when building from source.

## Project updates (2026-11-05)

### Project

- **Releases can be checked against this repo.** From the next release on, the release notes list the APK's SHA-256 checksum, and each APK gets a signed build provenance attestation from GitHub: `gh attestation verify <apk> -R VoidedKN0X/MemoCtrl` shows it was built by this repo's build workflow from the tagged commit. The release is now published with GitHub's own `gh` tool instead of a third-party action.
- **Least privilege in CI:** every workflow starts with no permissions, and each job gets only what it needs. Only the job that publishes a release can write to the repo, and only it can create attestations.
- **Workflow security check:** a new workflow runs zizmor, a security linter for GitHub Actions, on every change to the workflows. zizmor is installed at one pinned version, checked against its published file hashes.
- **Code scanning:** GitHub's CodeQL analyses the Kotlin code weekly and on every app change; results go to the repo's Security tab and never block a release.
- **Dependency verification:** a new, manually started workflow records the SHA-256 checksum of every library and plugin the build downloads, so the build can refuse anything that doesn't match. No app changes, so no new version.

## v0.4.6 (2026-11-05)

A small security fix. MemoCtrl works exactly as before, including plain HTTP to your own Memos server on your home network or over Tailscale.

### Security

- **A redirect can no longer move an unencrypted connection to another server.** Plain HTTP is only used for a Memos server address you chose after the "unencrypted" warning. Until now that check looked only at the address a request started at, so if your server (or something between you and it) answered with a redirect to a different address, MemoCtrl followed it over plain HTTP. Every step of a redirect now has to be an address you allowed for HTTP; otherwise the request stops with the "blocked an unencrypted connection" error. Redirects within your own server, and redirects up to HTTPS, keep working.

## v0.4.5 (2026-11-05)

A security and privacy check of the whole app and its repo. MemoCtrl works exactly as before.

### Security

- **Release builds no longer write debug or info messages to the phone's log**, from MemoCtrl or from the libraries it uses. MemoCtrl itself never logged your memos, server address or token, and now nothing from its libraries ends up there either.
- **One less entry point for other tools.** A receiver that the baseline-profile library adds for adb and app-store tooling is removed. Only the system could use it, but MemoCtrl doesn't need it.

### Project

- **Build checks:** every build now verifies that the Gradle wrapper is an official Gradle release, and checks that no Google Play services, Firebase, ML Kit, Play Core or Tink library has made it into the app.
- **Repo:** signing keys, keystore settings and Google service files are ignored by git, so they can't be committed by accident.
- **README:** the permissions table now lists every permission the app has (network state, keeping the phone awake during a sync and setting sync up again after a restart were only mentioned in a sentence), the Privacy section says MemoCtrl is Google-free and has no update check, and the Ctrl series list has every app in the series, including CallCtrl, ClockCtrl, ContactCtrl, DateCtrl, LijnCtrl, MailCtrl, RecorderCtrl and TextCtrl.

## Project updates (2026-11-03)

### Project

- **README:** the Ctrl series list now links to ChatCtrl, the Matrix chat app in the series. No app changes, so no new version.
- **README:** the Ctrl series list now includes SumCtrl, the offline calculator, unit converter and work-tools app. No app changes, so no new version.

## v0.4.4 (2026-11-02)

Safer handling of pictures and attachments from the server, and a friendlier GitHub page.

### Security

- **Pictures in a memo are only loaded from web addresses.** A picture in the memo text that points to a file on the phone (a `file:` or `content:` address) or any other non-web address is no longer loaded; it shows as a link instead, like pictures from other websites.
- **Attachment links from the server must be web addresses.** An attachment whose external link isn't an `http://` or `https://` address is now treated as a normal file on your Memos server, so a memo can never make MemoCtrl open, share or show a file from the phone.
- **Attachment file names are cleaned in full** when an attachment is downloaded to open it in another app, so an odd name sent by the server can't end up outside MemoCtrl's own folder.
- **Only MemoCtrl's own attachment files are kept during sync.** When syncing, an attachment's saved copy on the phone is only reused, opened or uploaded if it's inside MemoCtrl's private attachments folder. A file address left behind by an older version that points anywhere else is ignored, and the attachment is downloaded from your server again when needed.

### Project

- New **SECURITY.md**: how to report a security problem privately, and the release key's fingerprint.
- New **issue forms** for bug reports and feature requests, with a reminder to remove server addresses, tokens and personal info.
- **README**: clearer install steps for people new to GitHub, a new "Is it safe to install?" section with every permission explained, "How MemoCtrl is made", the full Ctrl series list, and the empty Screenshots section removed.

## v0.4.3 (2026-11-02)

### Fixed

- **Bottom sheets no longer show a stray grey box or outline.** Sheets that slide up from the bottom had a thin grey rectangle drawn partway down the open sheet, sometimes cutting across the first row, plus a stray rounded outline near the top of the screen. The outline was drawn at the sheet's starting position rather than where the sheet actually is. Sheets are now a plain surface with rounded top corners and no outline; the dimmed background already sets them apart. This fixes every bottom sheet in MemoCtrl:
  - the ⋮ menu of a memo (pin, edit, share, copy, archive, delete…)
  - choice sheets in Settings (Lock again, Edit gesture) and in the widget setup (tag, number of memos)
  - the visibility picker in the editor (Private, Protected, Public)
- Dialogs keep their thin border, and popup menus keep the flat look from 0.4.2. Nothing else about how sheets work has changed.

## v0.4.2 (2026-11-02)

### Fixed

- **Popup menus no longer show a grey box.** The tag picker in the editor (the **#** button: "New tag" and your existing tags) had a grey, square-ish shadow edge around it, most visible in light mode. It's now a flat Signal surface (white in light mode, graphite in dark mode) with 16dp rounded corners, a thin card border and no shadow.
- **Menu text and icons follow the theme**: menu entries use the normal text colour, icons the grey secondary colour, and disabled entries are greyed out, in both light and dark mode.
- All popup menus in MemoCtrl now share this one style, so any menu added later looks the same. Nothing else about how the menus work has changed.

## v0.4.1 (2026-10-25)

### Fixed

- **Moving memos to a server can no longer lose pictures or files.** Attachments are now copied to the server account first and the originals on the phone are only removed once every memo has moved; a file that couldn't be copied stays where it is, and its memo keeps showing it. Before, a file could disappear if the move stopped halfway. If the move fails, "On this phone" stays as it was.
- **An unposted memo of "On this phone" moves along** as the draft of the server account you move to (unless that account already has a draft), instead of being thrown away.
- **Files of memos you deleted on "On this phone" are no longer copied** when moving memos to a server.
- **No crash when you leave or close MemoCtrl with the app lock on "As soon as you leave"**: pressing Back on the first screen or swiping MemoCtrl away from recent apps could make the lock screen or fingerprint prompt open on a screen that was already closing. MemoCtrl still locks, and opens on the lock screen next time.
- **No crash when leaving the app while writing a very long memo**: Android refuses to keep very large texts when it puts the editor away, which closed the app. Long texts are still kept by the draft or autosave.
- **Turning the app lock on or off, and "Forgot PIN?", always finish**, even when the PIN screen closes halfway; before, the logins could stay half encrypted until the next unlock.
- **Syncing by hand keeps going when you switch tabs** instead of stopping halfway, which could post a memo twice.
- **"Forgot PIN?" also deletes unsaved edits** kept from an editor the app lock closed, and now says that memos of "On this phone" are deleted for good too.
- **Unexpected errors in background work (sync, widgets, saving drafts) no longer crash the app**; they show in the sync status as before. A broken share from another app is ignored instead of crashing MemoCtrl.

### Security

- Two parts WorkManager adds to every app are switched off: its debugging receiver and the permission to run as a foreground service. Background sync uses neither.
- Photos taken for a memo and attachments opened in another app are copies in MemoCtrl's cache; copies older than a day are now cleared at start-up (the memo keeps its own copy).

## v0.4.0 (2026-10-25)

### New

- **Rename and delete tags.** Long-press a tag on the Tags tab for **Show memos**, **Rename** and **Delete tag**. Before anything changes, MemoCtrl tells you how many memos have the tag and asks you to confirm.
  - **Rename** changes `#old` to `#new` in the text of every memo that has it, archived ones included, and renames its sub-tags too (`#work/meetings` becomes `#job/meetings`). Tags inside code or links are left alone, the same way Memos ignores them.
  - **Delete tag** takes the tag (and its sub-tags) out of the text of every memo that has it, along with the space next to it. The memos themselves stay.
  - **Works offline:** the memos are changed on the phone straight away and sync to your server like any other edit, now or when it can be reached. Memos 0.27 and newer have no tags of their own to rename, so MemoCtrl always rewrites each memo there. On Memos 0.21 MemoCtrl uses the server's own rename when you're online and none of those memos have unsynced changes, then fetches the result; deleting a tag there also takes it off the server's tag list.
  - A new tag name can't be empty or contain spaces or `#`.
- **Background sync.** Under your profile picture › **Settings > Background sync**, choose **Off** (the default), **Every 15 minutes**, **Every 30 minutes**, **Every hour** or **Every 6 hours**. It's the same sync as pull to refresh, for the account you're using, and the home-screen widgets update after it.
  - **Only on Wi-Fi** waits for Wi-Fi or another unmetered network; **Only while charging** waits until the phone is plugged in. Without either it still only runs when the phone has a connection.
  - **Tell me when it fails** (off by default) shows a quiet "Background sync failed" notification that never contains memo text, an account or a server name. Turning it on asks for permission to show notifications (Android 13+); it disappears after the next sync that works.
  - Android picks the exact moment so it saves battery. Background sync skips a server whose Memos version needs confirming (sync by hand to confirm it), and doesn't run while MemoCtrl is locked with the app lock, because your login stays encrypted until you unlock.
  - MemoCtrl still syncs every time you open it, as before.
- **Use without a server (local-only mode).** The first screen now has **Use without a server**, and **Servers and accounts** has it as an account of its own ("On this phone"). Memos you write there are kept only on the phone, with their pictures and files in MemoCtrl's private storage, and nothing is ever sent anywhere.
  - Everything that doesn't need a server works: the editor (formatting, tasks, tags, pictures, camera, files, location), pin, archive, edit, share, copy and delete, the Tags tab with the heatmap and the new rename and delete, offline search, the Archive and Attachments pages, drafts and autosave, and the **Memos** and **Memory** widgets.
  - Things that need a server are hidden for this account: the **Explore** tab, the sync button and sync status, who can see a memo, **Share link**, the server details and the client certificate, and the Background sync settings.
  - Deleting a memo there deletes it (and its files) right away, since there's no server to tell.
  - **Move memos to a server:** add a server account, then tap **Move memos to a server** on the You page of "On this phone" (or under **Servers and accounts**) and pick the server account. Every memo, with its pictures and files, becomes a new memo there, keeping its date, pinned and archived state (and its location on Memos 0.27 and newer), and is uploaded with the next sync (it waits on the phone if you're offline). "On this phone" is removed afterwards. Without a server account yet, it offers to add one first.
  - **Delete local memos** (instead of Sign out) removes "On this phone" and everything in it for good, after asking.
  - The app lock, Hide in screenshots and Hide in recent apps work the same with it.

### Changed

- The README no longer lists the local-only mode under "Planned".
- MemoCtrl now uses WorkManager (AndroidX, open source, no Google services) to run the background sync.

## v0.3.0 (2026-10-25)

### New

- **Light mode that follows the device theme.** MemoCtrl now switches between the dark Ctrl / Signal look and a new light one ("Signal Light") on its own, following your phone's dark theme setting (and its schedule, if you use one). It changes straight away, even while the app is open. There's still no theme setting in the app, and no Material You colours: it just follows the phone.

### Changed

- **Signal Light colours**: a warm off-white background (#F5F5F1), white cards and sheets with soft grey borders, near-black text and grey secondary text.
- **Accent in light mode**: hero cards, the main buttons (Post, Save, New memo, Sign in, Support MemoCtrl), the selected tab, switches that are on, the PIN dots and the lock badge keep the same lilac fill (#B48CFF) with dark content. Text and icons in the accent colour use a deeper violet (#6A3BDB) on light backgrounds so they stay readable: the slash in MEMO/CTRL, #tag chips, @authors, the pinned icon and pinned-memo border, links and #tags in memo text, the visibility button in the editor, focused text-field borders and cursors, spinners, the outlined fingerprint key and the accent icons on empty screens. In dark mode these stay #B48CFF as before.
- **Switches in light mode**: grey (#DCDCD5) with a darker grey knob when off, lilac with a dark knob when on.
- **Memo heatmap on the Tags tab** uses shades that show on both backgrounds: in light mode it goes from pale lilac (one memo) to deep violet (five or more), and empty days are light grey.
- **Lock screen in light mode**: white keys with a thin grey border, empty PIN squares with a grey outline, the lilac lock badge and PIN dots.
- **Floating tab bar in light mode**: white at 92% with a thin grey border; the selected tab stays a lilac block.
- **Errors in light mode** use a deeper red (#D93636) so they're readable on white.
- **Status and navigation bar icons** switch with the theme: light icons in dark mode, dark icons in light mode, always on the app's own background.
- **Home-screen widgets** follow the phone's theme too: white cards on a light background in light mode, the dark look in dark mode, with violet or lilac accents to match.
- **The full-screen picture viewer stays black in both themes**, so photos are shown on a neutral dark background.
- Every screen, dialog, menu and sheet now picks its colours from the current theme (internally: two palettes, `CtrlColors.Dark` and `CtrlColors.Light`, with the accent still defined in one place).

## v0.2.0 (2026-10-25)

MemoCtrl gets the new **Ctrl / Signal** look shared by the whole Ctrl series. Only the look changes: every screen, feature, setting and gesture works as before.

### Changed

- **New dark look everywhere**: a near-black background (#08080A), graphite cards (#141417) with thin borders, light text and one lilac accent colour (#B48CFF) instead of the marigold yellow. Buttons, switches, the selected tab, links, #tags, the memo heatmap and the lock screen all use that accent.
- **New fonts, built into the app**: Space Grotesk for all text and headings, and JetBrains Mono for times, counts, labels and code. They replace Manrope. Both are free fonts (SIL Open Font License 1.1, licence files included) and ship inside the app, so nothing is downloaded.
- **New top bar**: the main tabs show the MEMO/CTRL wordmark (the slash in the accent colour) with your profile picture on the right, then the tab's name in big type. Your profile picture is now a rounded square with your initials and a small accent square in its corner while the server is reachable (the last sync didn't fail). Tapping it still opens the You page and settings.
- **Other screens** (a memo, a tag, the editor, You, Settings, Accounts, Archive, Attachments) get a square back button next to the title instead of the plain arrow bar.
- **Memo cards**: graphite cards with a thin border, the time in mono capitals, and the memo's #tags as small chips underneath (tap one to open that tag, same as tapping the #tag in the text). Pinned memos keep an accent border. Explore cards and the memo page show the tag chips too.
- **New memo button**: an accent rounded rectangle instead of a round pill.
- **Editor**: the Post / Save button is an accent button in the new top bar (the close button is a square X). The text sits in a bordered card, the H1/H2/H3 buttons use the mono font, and the visibility button shows its name in accent mono capitals.
- **Tags tab**: your number of memos is now a big accent card at the top, with the number of tags and days in two cards next to each other below it, and the heatmap in its own card in shades of the accent. Each tag shows its memo count on the right in mono.
- **Bottom tabs**: a floating bar with a thin border and square corners. The selected tab is an accent block with its icon and name; the others show just their icon. Tablets keep the side rail, in the new colours.
- **Switches**: a new rounded-square switch (accent with a dark knob when on, grey when off). They still work with TalkBack as switches.
- **Settings and You**: grouped settings sit in bordered cards with small mono section labels and thin lines between rows; row icons are outlined and grey. The You page shows a large accent square with your initials, your name and the server address in mono. **Support MemoCtrl** is now an accent button at the bottom, followed by the version and a "GOOGLE-FREE · TELEMETRY-FREE · ARM64" footer.
- **Lock screen**: an accent square with a lock, "VKNXWORKS · CTRL" above a big "Locked", square PIN dots, and a keypad of rounded keys with mono digits. The fingerprint key (outlined in accent) sits left of 0 when fingerprint unlock is on; when a longer PIN or a new PIN needs confirming, that spot becomes the accent OK / Next / Done key. The lock itself, the PIN rules, fingerprint unlock and "Forgot PIN?" work exactly as before.
- **Sign-in, search, dialogs and menus**: text fields are bordered cards whose border turns accent while you type; the password/token choice uses accent segments; dialogs and bottom menus use the graphite surface with rounded corners and a thin border.
- **Empty and error screens** show their icon in the accent colour on a bordered square, and the Retry button is a bordered button.
- **Home-screen widgets** use the new colours and corner shapes too.
- **Status and navigation bars** always use light icons on the app's dark background, edge to edge.

### Removed

- **Theme and Material You colour settings**: Ctrl / Signal is dark only, so **Settings > Appearance** (Theme: System / Light / Dark / Black, and Material You colours) is gone. If you had picked Light, System or Black, or turned Material You on, MemoCtrl now shows the dark look anyway; the old choice is kept but does nothing.
- **Frosted-glass blur behind the tab bar**: the bar is now a solid, slightly see-through graphite. The blur library (Haze) is no longer part of the app.

## v0.1.10 (2026-10-21)

### Fixed

- **Fingerprint unlock works again after you leave the app.** Once you'd left MemoCtrl with the back gesture or by swiping home, the lock screen no longer asked for your fingerprint when you came back, and tapping **Use fingerprint** did nothing either; only the PIN worked until the app was force-closed. The fingerprint prompt was asked for while the app was still coming back on screen, and the phone dropped it without answering, which left MemoCtrl waiting for an answer that never came. Now the prompt only opens once MemoCtrl is fully back on screen, a prompt that never answered can't block the next one, and the lock screen offers your fingerprint again every time you come back to it, not just the first time after it locked. The same applies to the one-time check with your phone's screen lock for people updating from the old app lock.

## v0.1.9 (2026-10-21)

### Security

- **Attached pictures from other websites now follow "Load pictures from other websites" too.** A memo's attachment can be just a link to a picture on another website. Those pictures were loaded straight away in the memo list, the Attachments page, Explore and the full-screen viewer, even with **Load pictures from other websites** off, so that website could see when you read the memo. Now, with the switch off (the default), such a picture shows as a tile with its name and the website's address instead; tapping it opens the picture in your browser. Pictures stored on your Memos server and pictures on your phone still show as before.
- **Shared files can't point back to MemoCtrl's own files any more.** A share from another app with an address like "content://0@…" (with a user number in front) slipped past the check that stops other apps from making MemoCtrl attach its own private files to a memo. That form is now recognised and refused too.
- **Server logins are always sealed with your app PIN when the app lock is on.** If MemoCtrl was closed at exactly the wrong moment while you turned the app lock on, your saved logins could stay protected by the phone's keystore only, without the extra encryption from your PIN. MemoCtrl now checks this every time you unlock and seals any login that isn't sealed yet.

## v0.1.8 (2026-10-21)

### Fixed

- **Clear message for an attachment without a name**: if the Memos server ever sends an attachment that has no name, MemoCtrl now says "The server sent an attachment without a name, so MemoCtrl can't show it." instead of a technical message in English only. All of MemoCtrl's text now comes from its text file, ready for translations.

### Changed

- **README**: the App lock and privacy setting paths now start at your profile picture (tap your profile picture › Settings › Privacy and security)

## v0.1.7 (2026-10-21)

### Changed

- **Hide in screenshots** and **Hide in recent apps** are now two separate switches in **Settings > Privacy and security**, both off by default. **Hide in screenshots** makes screenshots and screen recordings show a blank screen (the recent-apps view too). **Hide in recent apps** only shows a blank card in the recent-apps view, so screenshots still work. They replace the single "Hide in screenshots and recent apps" switch from 0.1.6: if you had turned that on, both new switches are on after the update, so nothing changes for you.
- **Nothing changes for people who never turned it on:** MemoCtrl was only hidden from screenshots while signing in and on the lock screen, and that stays the same. With the app lock on, the recent-apps view still always shows a blank card, because a preview there would show your memos without the PIN.
- **The Memos widget's settings screen follows both switches too.**

## v0.1.6 (2026-10-21)

Settings now follow the same layout as the other Ctrl apps, and a few more places keep your memos and login private.

### New

- **Hide in screenshots and recent apps** (**Settings > Privacy and security**). When it's on, screenshots, screen recordings and the recent-apps view show a blank screen instead of MemoCtrl. It works with or without the app lock.

### Changed

- **Settings are in the same order as in every Ctrl app:** Appearance first, then Privacy and security (app lock, change app PIN, fingerprint unlock, lock again, hide in screenshots, pictures from other websites and the client certificate), then Writing and Search. Theme and wallpaper colours have icons like the other rows.
- **Plurals read correctly:** "1 change waiting to sync", "1 memo" on a tag, and the sign-out warning no longer say "1 changes" or "1 memos".

### Security

- **The sign-in screen is always kept out of screenshots and screen recordings**, not only the recent-apps view, because your password or access token is typed (and can be shown) there.
- **The lock screen and every PIN screen are kept out of screenshots and screen recordings**, so a recording can't show the PIN being typed.
- **Copied memo text is marked as sensitive:** Android's clipboard preview and keyboards with a clipboard history don't show or keep it.
- **Share to MemoCtrl only accepts content another app really shares.** File paths, and links that point back to MemoCtrl's own private files, are ignored, so another app can't make MemoCtrl attach its own files to a memo.

## v0.1.5 (2026-10-21)

### Security

- **Trips out of the app no longer skip the lock if you stay away.** Taking a photo, picking pictures or files, sharing or opening an attachment still doesn't count as leaving the app, but if you don't come back within 5 minutes (or your "Lock again" time, if that's longer), MemoCtrl locks anyway. Before, such a trip never locked, however long you were gone.

## v0.1.4 (2026-10-21)

### Fixed

- **Adding a second account on the same server no longer sends the first account's access token.** Signing in and checking a server never get another account's token attached, even when it's the same server.
- **Unsaved changes aren't lost when the app locks.** If the lock closes the editor while you're writing, a new memo is kept as your draft, and changes to an existing memo come back the next time you edit it ("Restored your unsaved changes"). With autosave on, everything was already saved.
- **Each Memory widget opens its own memo.** With more than one Memory widget, tapping any of them used to open the memo shown on the last one that refreshed.
- **Updating from the old app lock no longer gets stuck** on a phone that has no screen lock or fingerprint any more: MemoCtrl goes straight to choosing an app PIN.

## v0.1.3 (2026-10-21)

The app lock now works the same way as in every other Ctrl app, with the strongest protection of the options we compared.

### Changed

- **App lock now has its own PIN**, separate from your phone's screen lock. It needs at least 6 digits, and very obvious ones (like 111111 or 123456) are refused. Someone who knows or has seen your phone's PIN can't open MemoCtrl with it.
- **Updating with the app lock already on:** the first time you open MemoCtrl, unlock once more with your fingerprint, face or screen lock as before, then choose your app PIN. You can't skip this step.
- **Fingerprint unlock is optional** (**Settings > Privacy and security > Unlock with fingerprint**). It only accepts strong biometrics such as the fingerprint sensor, not face unlock that only uses the camera, which a photo can sometimes fool. The PIN is still needed after the phone restarts and at least every 72 hours, the same as Android does for your screen lock.
- **"Lock again" now defaults to "As soon as you leave the app"** if you never changed it. Every other choice (1, 5 or 15 minutes, 1 hour, or only when the app restarts) is still there, and the camera, gallery, file picker and share sheet still don't count as leaving the app.
- **Change app PIN** is in Settings; it asks for your current PIN first. Turning the app lock off also asks for the PIN.
- **Widgets don't sync while the app lock is on**, because the login stays encrypted until you unlock. They still show "MemoCtrl is locked".

### Security

- **Your server login is encrypted with your PIN while MemoCtrl is locked.** The key that decrypts it only exists in memory while the app is unlocked, and is wiped the moment it locks. A locked app, or a copy of its files, can't use your access token.
- **The PIN can't be guessed off the phone.** It's never stored. It's stretched with 600,000 rounds of PBKDF2 and mixed with a secret held in the phone's secure hardware (StrongBox where available), so copying MemoCtrl's files to a computer isn't enough to try PINs there.
- **Wrong PINs lock the screen**: after 5 tries you wait 30 seconds, doubling with every further 5 wrong tries up to 15 minutes. Restarting the app or the phone, or changing the clock, doesn't reset the wait.
- **Fingerprint unlock can't be faked**: the fingerprint has to unlock a key in the phone's secure hardware, so a tampered "success" on a rooted phone doesn't open the app. Adding a new fingerprint turns fingerprint unlock off until you turn it on again with your PIN.
- **Forgot your PIN?** The lock screen offers to sign out of every account and delete the memos, pictures and drafts kept on the phone. Because the PIN encrypts your login, there's no way around it. Everything on your Memos server stays.

## v0.1.2 (2026-10-21)

### New

- **Choose when the app lock asks again.** With the app lock on, **Settings > Privacy and security > Lock again** sets how long MemoCtrl can be in the background before it asks for your fingerprint, face or screen lock again: as soon as you leave the app, after 1 minute (the default, as before), 5 minutes, 15 minutes or 1 hour away, or only when the app restarts.

### Changed

- **Taking a photo, picking pictures or files, sharing a memo and opening an attachment no longer count as leaving the app.** Coming back from the camera, gallery, file picker, share sheet or the app that opened a file doesn't ask you to unlock again, even with "As soon as you leave the app". Going to the home screen or another app yourself still does.
- **App lock description** in Settings now also mentions that the widgets hide your memos while the lock is on.

## v0.1.1 (2026-10-21)

### New

- **Sign in with your username and password.** The sign-in screen now has two options: **Password** (the default) and **Access token**. With a password, MemoCtrl signs in once and asks your server to make an access token just for the app, named after your phone (for example "MemoCtrl on OPPO …"); from then on it only uses that token. Works with Memos 0.21 and 0.27 to 0.31. **Access token** is still there for accounts that sign in with SSO, or if you'd rather make the token yourself.

### Security

- **Your password is never kept.** It's only sent to your server for that one sign-in, held in memory while the sign-in screen is open, and never written to the phone. The short sign-in session is ended right after the app's token is made.
- **Signing out revokes the app's token.** For accounts signed in with a password, signing out (from the You page or **Servers and accounts**) also deletes MemoCtrl's access token on your server, when the server can be reached. You can also see and revoke it yourself in Memos under **Settings > My account > Access tokens**.

### Changed

- **README**: Getting started describes signing in with your username and password, with the access token as the alternative.

## v0.1.0 (2026-10-20)

The first release of MemoCtrl: a client for your self-hosted Memos server, in the Ctrl series design.

### New

- **Sign in with an access token** to your Memos server (Memos 0.21, and 0.27 to 0.31). The address can be typed with or without `https://`; plain HTTP only works after a clear "unencrypted" warning. Servers newer than MemoCtrl knows ask before you continue. Several servers and accounts can be signed in at once, and you switch between them under **Servers and accounts**.
- **Memos tab**: your timeline, pinned memos first and outlined in the accent colour. Long memos are shortened with **Show more**. Pull down to sync. The **New memo** button writes a new one.
- **Works offline.** Every memo is kept on the phone. Changes you make are saved there first and sent to your server right away, or as soon as it can be reached. When a memo was changed both here and on the server, the server's version is kept and yours is saved as a new memo, so nothing is lost. The sync button at the top shows when changes are waiting or the last sync failed.
- **Editor** with a formatting bar (headings, bold, italic, strikethrough, code, quotes, bulleted and numbered lists), tasks (`- [ ]`), tags (pick one you used before or start a new one), pictures from your gallery, photos straight from the camera, any file as an attachment, a location, and who can see the memo (private, signed-in users of your server, or public). Pressing Enter on a list item starts the next one.
- **Drafts**: a new memo you close without posting can be kept as a draft and opens again next time.
- **Autosave** (Settings): every change is saved as you type and synced in the background, instead of when you tap Post.
- **Memo actions**: pin and unpin, edit, share the text, copy the text, share a link to the memo on your server, archive, and delete (it asks first).
- **Tick tasks** right in the timeline or a memo's page; only that checkbox changes in the memo.
- **Memo page** with the whole text (you can select and copy parts of it), pictures, files, location, the full date and who can see it.
- **Markdown** the way Memos shows it: headings, lists, tasks, quotes, code blocks, tables, links and pictures. Single line breaks are kept.
- **Tags tab**: how many memos and tags you have and how many days you've used Memos, a heatmap of the days you wrote (darker means more memos), and every tag with its number of memos. Tapping a #tag anywhere shows the memos with that tag and its sub-tags; **New memo** there starts with the tag already filled in.
- **Explore tab**: memos people on your server shared publicly or with signed-in users, with who wrote them. It loads more as you scroll.
- **Search tab**: finds memos on the phone by their text, so it works offline. Archived memos can be included (Settings).
- **Archive** (on the You page): restore archived memos to the timeline, or delete them.
- **Attachments** (on the You page): every picture and file in your memos. Pictures open full screen: swipe between them, pinch or double-tap to zoom, and share them. Files open in the app you choose and are kept on the phone after the first time, so they open offline too.
- **Locations**: add where a memo was written, typed in or from the phone's GPS (Memos 0.27 and newer). Tap it to open it in a map app, or OpenStreetMap in the browser.
- **Share to MemoCtrl** from other apps: text, links and pictures start a new memo.
- **Home screen widgets**: **Memos** shows your latest memos (pinned first), optionally only one tag or only pinned ones, with buttons to sync and to write a new memo. **Memory** shows a random memo, a different one each time it refreshes. Tapping a memo opens it (or the editor, if you open memos with a tap).
- **Launcher shortcut** "New memo" (long-press the app icon).
- **Edit gesture** (Settings): open memos in the editor with a tap, a double-tap or a long-press, or only from the menu.
- **Themes**: follow the system, dark, light or pure black, and optionally your wallpaper colours.
- **Tablets and foldables** get a side rail instead of the bottom bar.

### Security

- **App lock** (Settings): asks for your fingerprint, face or screen lock when MemoCtrl opens and after a minute away. It's confirmed before it turns on, the recent-apps screen shows a blank card, and the widgets show "MemoCtrl is locked" instead of your memos.
- **Access tokens are encrypted** on the phone with a key held in the Android Keystore, and are only ever sent to their own server. Pictures and files of private memos are fetched with the token, but only from your server's own address.
- **Nothing leaves through redirects**: the token, cookies and the text or files you send are never passed on when a server redirects to another address, and an HTTPS connection is never redirected to plain HTTP.
- **Client certificates** (mutual TLS) for servers behind a proxy that asks for one. The certificate stays in Android's own certificate store; MemoCtrl only remembers which one you picked.
- **Pictures from other websites aren't loaded** unless you turn it on in Settings. They show as a link instead, so those sites can't see when you read your memos.
- **Location uses GPS only**, never network location (which can send nearby Wi-Fi networks and cell towers to an outside service), and is only asked for when you tap "Use current location".
- **No backups** of the app's data to the cloud or to a new phone: your memos live on your own server.
- **Home network permission** (Android 17 and newer) is only asked for when your server's address is on your home network.

### Privacy

- **Telemetry-free, Google-free and de-Googled.** No analytics, crash reporting, usage stats or tracking of any kind, and no Google Play services or Firebase. MemoCtrl only talks to your own Memos server (and, if you allow it, sites that pictures in your memos link to).
