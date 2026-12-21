# Everyday tasks

These English commands use the floating bar unless the section also mentions the home screen. The bar needs Android Accessibility. Some apps hide their content, and Android can restrict access to Settings. A request can stay unverified even when a destination opens.

## Follow a task through interruptions

- Try **Wake me at eight on weekends**. Answer **In the morning** or **Actually nine PM**. The question expires after a minute. Pocket Live keeps the schedule for this one reply.
- Try **Turn off Wi-Fi, then turn on Bluetooth** only if you want those settings changed. Pocket Live checks each switch independently. If Android hides a control, check that step manually.
- For **Turn on Wi-Fi, then open Clock**, check the progress card after an interruption. **Resume** reads the setting again. It stops if the state changed.
- When a search offers two choices, **The second one** refers to the order you heard. A changed or ambiguous item can require another answer.

## Work with visible information

| Try saying | What to expect |
| --- | --- |
| What gate is listed for my evening train? | One named row with a printed field such as Gate 07. Say **Show source** to locate the current row. |
| Text that gate number to Sam | Within a minute of the lookup, choose the contact or enter a number, then check the editable body. Keep the original app visible behind the review. You send from Messages. |
| If the pickup time is after six this evening, draft a text saying I’ll be late | Show one pickup row with **Today** and an explicit time like **Time 6:30 PM**. An equal time skips review. |
| List the unread updates from this morning | One visible list with explicit statuses and day labels. The scan moves forward up to twice. Results use visible row text, so visually identical rows count once. |
| How much are the two selected items together? | Select the rows in the source app first. Use one currency with a line amount or a labeled quantity and unit price. |
| Put this invitation on my calendar | Select one message containing a title on the first line, a second line such as **2027-03-08 14:00 - 15:00**, and an optional **Where** line. Review and edit the details, then save in your calendar app. |

## Pick a document or photo

- From the home screen or the bar, ask **What is the balance due on this statement?** Choose a local, unlocked PDF on Android 15 or newer. Only the first ten pages of a file up to 25 MB are checked. Labels and currency amounts must appear together in selectable text.
- On Android 14 or newer, ask **Read the room number from this photo**. Choose a photo. If provider image sharing is enabled, the review shows the provider before uploading the resized photo. Check its estimated region and correct the value locally. No OCR model is bundled for this.
- In the email review, choose **Attach document**. Inspect the name and size and use **Replace** or **Remove** if needed. The chosen email editor gets temporary read access to the attachment. Send from that editor.

## Check availability

On the home screen or bar, try **Find 45 minutes tomorrow between 2 PM and 5 PM**. Confirm the displayed day and times before checking. The app uses visible calendars in your device time zone. It needs read access. No events are created.

## Connect a public service

Use **Connected service** under provider and privacy controls or say **Manage service**. Enter an HTTPS MCP endpoint without credentials, query parameters or fragments. Discovery lists eligible read-only tools. Choose one tool from a service you trust. Read-only is a promise made by the server.

Try **Look up library hours with my connected service**. Review the public text before tapping **Look up**. Only the reviewed query enters the tool call. Keep personal information out of it. Results appear as text. **Disconnect** clears the selection and cancels pending work. It cannot retract an already submitted query.

This client uses Streamable HTTP, protocol 2025-06-18, and the first tools page. It accepts one required string argument named `query`, at most 512 characters, and one text response up to 2,000 characters. The server must declare `readOnlyHint` and support unauthenticated requests. If the tool schema changes, reconnect and review it again.

For development, `POCKET_MCP_LOOPBACK=1 bash offline/check.sh` from this directory adds an HTTPS replay bound to the loopback interface. It uses an ephemeral test certificate.

## Compare two routes and review an arrival text

Ask **Compare routes by bus**. Enter a starting place, two distinct destinations and one departure time. The review shows which service receives these details. Use public places. The form does not request GPS. Choose a route to keep just the arrival estimate for up to two minutes. Choose **Review arrival text** or say **Let Pat know when I’ll arrive** in the bar. Check the number, date and time before continuing. If the estimate expires, compare again.

This requires a compatible connected service. The reviewed `query` is a JSON string containing `origin`, `destinations` (two names), `mode` (bus, walk, drive, train, bike or transit) and `departure`. Return one JSON text result with exactly `origin`, `observed` and `routes`. Each of the two routes has exactly `destination`, `mode`, `departure` and a positive integer `minutes`. Both timestamps use Unix milliseconds. Echo the exact place names, mode and departure. Return no comparison for ambiguous places. A response older than two minutes is rejected.

## Work from selected messages

Use the floating bar while the source app shows the selection. Apps must expose the selected text to Android accessibility.

- Select a single update like **Release due 2027-03-08**. Say **Remember deadline for Release**. Within two minutes, select the corresponding update in another app and say **Compare deadlines**. Check the two excerpts and dates before deciding which to use.
- Select up to five messages in one thread and ask **Make a checklist from the action items in these messages**. The review recognizes explicit lines like **TODO: Add screenshots** or **Sam will review by Friday**. Check each source and edit the text. Try **Change item one to Sam will review by Monday** or **Remove item two** with **Edit by voice**. Saving creates a fresh local checklist.

## Organize files and share pictures

- Ask **Rename files**. Choose a folder of up to 200 entries, enter a prefix and select up to ten writable files. Preview by modification date or selection order. Check every name before approving. The provider renames one file at a time. Stopping leaves completed changes in place. If a result is uncertain, check the folder before starting again.
- Ask **Share photos** and choose two to five images. Numbers reflect the order returned by the picker. Say **Remove photo two** with **Edit by voice**, or type the edit. The original numbers stay in place. Check the remaining count and pictures, then open the system share sheet. Choose the destination there. Only the remaining pictures are included. Pocket Live cannot confirm delivery.
