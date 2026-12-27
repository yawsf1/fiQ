Create a complete, self-contained HTML presentation about the subject of THIS conversation. Its engine, transitions and animations are given below as real code: copy that code exactly. Everything else (content, colours, drawings, words) must come from our subject.

# 0. Before you start

- Take the subject, facts, names, audience, language and brand from this conversation and from any file I gave you. Write the slides and the speaker notes in the language I use for the project, unless I say otherwise.
- Ask me at most 3 short questions, and only if something essential is missing: who presents, to whom, how long. Otherwise decide yourself and tell me what you assumed.
- Never invent a number, a source, a quote, a customer or a result. If a slide needs a figure we do not have, use a fact we do have, or draw the mechanism instead. Mark examples as examples.
- Before writing code, show me in at most 15 lines: the one-sentence message, the palette with a reason for each colour, the recurring drawing, and the slide list. Then build the whole deck without waiting.

# 1. The result

- ONE `.html` file with CSS and JavaScript inline. No framework, no library, no external image. Every picture is SVG that you draw.
- If you can write files, create the file. If you cannot, print the complete code. If it is too long for one answer, stop at the end of a slide, say "continue", and resume exactly there. Never shorten with "…" or "same as above".
- A fixed 1280 × 720 stage, scaled to any screen. 18 to 22 slides (fewer if I give a short time: about 1 slide per 45 seconds).

# 2. Adapt the theme to the subject

Keep the structure of the design and change its skin.

1. **Palette.** Fill the variables of `:root` in the engine. `--bg` very light and slightly tinted, `--ink` very dark and tinted, `--acc` the main colour of the subject or brand, `--deep` a darker version of it for solid blocks, `--sun` one warm contrasting accent used sparingly, `--red` for danger, `--green` for good, `--pale` the lightest tint of `--acc`, `--sec` a readable grey, `--line` a light border. Text needs a contrast of at least 4.5:1. One colour = one meaning, in the whole deck.
2. **Fonts.** One characterful display font for titles, one very readable text font, one monospace font for code and data. Load them from Google Fonts with real fallbacks, or embed them if you can. They must support my language.
3. **One recurring drawing.** Choose a small isometric world that belongs to the subject (for a hospital: wards and corridors; for logistics: warehouses and trucks; for a school: classrooms; for software: machines and cables). Reuse its pieces on the title, the outline and the main diagrams, so the deck feels like one place.
4. **One slogan** on the title slide, in two short lines of ordinary size, then two short lines of huge size. It must state the contrast that makes the project worth it.

# 3. Design rules

- Flat and precise: 1px borders, corners of 3–4px, no gradient, no glass effect, no blurred shadow, no emoji, no stock icon set.
- Titles say the conclusion, not the topic: "Half of the cases are over in 30 minutes", not "Statistics".
- Each content slide has: the rail at the top, one title at `top:56px`, ONE dominant drawing or structure between y=112 and y=600, and one `explain` band at `top:616px; height:66px` with the sentence to remember.
- Margins of 56px: content stays between x=56 and x=1224, and nothing goes below y=682. The page number is in the bottom right corner.
- At most 90 words of visible text per slide. Details go to the speaker notes. No text under 12px, body text 14.5 to 20px.
- Never use the same layout twice in a row. Prefer a drawing that shows the mechanism to a list of cards. Never use a bullet list as the main content of a slide.
- Numbers are drawn: one square per case, bars at the true scale, lines with a visible scale. Put the source at the top right (`.src`).
- Right-to-left text gets `dir="rtl"` and the correct `lang`.

# 4. The motion language

Movement explains; it never decorates. The still picture of each slide must be complete without any animation.

| Class | Effect | Use |
|---|---|---|
| `a` | rises 12px and appears | titles, panels, text blocks |
| `up` | drops from 34px above | isometric objects, as if they were placed on a table |
| `late` | fades in | labels, bubbles, squares counted one by one |
| `grow` / `rise` | grows from the left / from the bottom | horizontal / vertical bars |
| `draw` | draws a line (the path needs `pathLength="1"`) | trends, routes |
| `flow` | dashes that march for ever | a permanent stream |
| `fly` | arrives from the left | things that are sent |
| `pulsebox` | blinks softly after 2.4s | the ONE thing to look at |
| `packet` | a small square that travels along a path | data, money, messages, people that move |

- Each animated element gets its delay: `style="--d:0.3s"`. The title is `0s`, then the drawing in the order I will tell it, with steps of 0.12 to 0.25s, and the `explain` band last. Everything has arrived within 2.6s; a count of many squares may use steps of 0.02s.
- A packet: `<rect class="packet" data-path="s5-a" data-dur="2.4" data-off="0.3" x="-5.5" y="-5.5" width="11" height="11" fill="var(--red)" stroke="#fff" stroke-width="2" opacity="0"/>`. It needs a `<path id="s5-a">` in the same slide. `data-dur` is the seconds for one trip, `data-off` (0 to 1) spreads several packets. Its colour is the meaning of what travels. Use packets on 6 to 9 slides, never on all.
- Slides change with a horizontal slide and a fade (already in the engine). Animations replay each time a slide is entered. Never add another transition.

# 5. Isometric drawing

All 3D objects use this projection, with `u` as the unit and (X, Y) as the origin on screen:

`sx = X + (x - y) * 0.866 * u` and `sy = Y + (x + y) * 0.5 * u - z * u`

- A box has three visible faces: top (base colour mixed with 35% white), left (base colour), right (base colour mixed with 35% `--ink`). Outline: 1.4px `--ink`, `stroke-linejoin="round"`.
- Compute the points with a small script or with real arithmetic. Never guess them. Draw from back to front.
- Windows, screens, doors and labels are smaller parallelograms on a face, in the same projection. A light grid of `--line` can show the ground.
- Give each important object a recognisable silhouette: stacked boxes, a roof, columns, a chimney, a screen, a counter.
- Connections are right-angled or isometric paths with small arrows. They pass between objects, never over a text.

# 6. The story

About 60% for the project and 40% for how it works. Adapt the titles and remove what does not apply.

1. **Title**: name, slogan, authors, the isometric world, 2–3 packets, one speech bubble that appears late.
2. **Outline**: 4 isometric blocks linked by a dashed loop with 2 packets on the left, the numbered parts on the right.
3. **Introduction**: centred, one strong question, nothing else.
4. **The problem in figures**: one mass of small squares or a trend, plus 2–3 fact panels with sources.
5. **The critical moment**: a timeline or a count that shows when it is too late.
6. **Why nobody solves it today**: each actor sees one piece; three parallel paths and packets of the same colour.
7. **The solution in one sentence**: a solid `petrol` block with the name and definition, next to three small mechanisms.
8. **How a person uses it**: a real screen of the product, redrawn in HTML/SVG, with a realistic example.
9. **The main mechanism**: the most beautiful diagram of the deck, with packets.
10. **The strongest moment**: a step by step story with times and states.
11. **Who gains**: 3–4 `case-file` columns with an isometric object on top of each.
12. **The main obstacle**: the vicious circle and the three ways it is broken.
13. **The other obstacles**: `lane` rows: obstacle, risk, our answer, what remains to be done. Be honest.
14. **The technologies or methods**: stacked layers, one reason for each.
15. **The architecture**: a full diagram with packets on the real routes.
16. **The heart of the design**: a class diagram, a data model, or the method, with links between the elements.
17. **Inside the engine**: 5–6 numbered steps, then ONE worked example with real numbers.
18. **The results**: one square per test, successes AND errors, before and after.
19. **What happens when it fails**: `lane` rows with a small animated diagram in each.
20. **The visual identity or the user experience.**
21. **Conclusion**: centred, one paragraph, the three next steps.
22. **Thank you**: a link or a QR code only if you can generate a correct one.

The rail shows 4 parts (for example: The problem, The solution, The obstacles, How it works) and highlights the current one with `class="on"`. Slides 1, 2, 3, conclusion and thanks have no rail.

# 7. Speaker notes

Fill the `NOTES` array with exactly one entry per slide, in order: `{title, notes:[2 to 4 sentences]}`. Write what I should SAY and do (pause, ask the room, point at something), the source of each number, and the answer to the question that the slide will provoke. Do not repeat the visible text.

# 8. The engine: copy it exactly

Change only the marked lines: language, title, fonts, the `:root` colours and the words "Next", "End" and "Page". You may ADD classes for a layout. Never change the existing motion rules or the script.

```html
<!doctype html>
<html lang="en"><!-- CHANGE: language, and dir="rtl" if needed -->
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>CHANGE</title>
<!-- CHANGE: fonts -->
<style>
:root {
  /* CHANGE: colours of the subject */
  --bg:#f6f9fc; --ink:#0c1c36; --acc:#0a5bd3; --deep:#0a3f8f; --sun:#ffc247; --red:#ab2520; --green:#14704f;
  --pale:#e0edfd; --sec:#485a77; --line:#d5dfeb; --card:#ffffff; --around:#dfe7f1; --softline:#4a78bd;
  /* CHANGE: fonts */
  --display:"Alexandria",Arial,sans-serif; --text:"Readex Pro",Arial,sans-serif; --mono:"IBM Plex Mono",Consolas,monospace;
}
* { box-sizing:border-box; margin:0; padding:0; }
html,body { height:100%; overflow:hidden; background:var(--around); color:var(--ink); font-family:var(--text); }
svg text { font-family:var(--text); }
svg text.disp,h1,h2,h3 { font-family:var(--display); }
svg text.mono,pre,code { font-family:var(--mono); }
ul { list-style:none; }
#app { display:flex; flex-direction:column; height:100vh; height:100dvh; }
#work { flex:1; display:flex; min-height:0; }
#viewport { flex:1; position:relative; overflow:hidden; min-width:0; min-height:0; }
#stage { position:absolute; left:50%; top:50%; width:1280px; height:720px; background:var(--bg); overflow:hidden; transform-origin:center; transform:translate(-50%,-50%); }

/* transition between slides */
.slide { position:absolute; inset:0; overflow:hidden; background:var(--bg); opacity:0; visibility:hidden; transform:translateX(100px);
  transition:opacity .45s ease, transform .6s cubic-bezier(.2,.75,.2,1), visibility 0s .6s; }
.slide.past { transform:translateX(-100px); }
.slide.active { opacity:1; visibility:visible; transform:none; transition:opacity .45s ease, transform .6s cubic-bezier(.2,.75,.2,1), visibility 0s; }

/* structure */
.art,.abs { position:absolute; display:block; }
.abs > svg { display:block; }
.rail { position:absolute; inset:0 0 auto 0; display:grid; grid-template-columns:repeat(4,1fr); height:34px; background:var(--card); border-bottom:1px solid var(--line); }
.rail li { font-size:14px; font-weight:500; color:var(--sec); padding:8px 56px; border-inline-end:1px solid var(--line); }
.rail li.on { background:var(--acc); color:#fff; }
h1 { position:absolute; left:64px; top:226px; font-size:40px; font-weight:700; line-height:1.16; letter-spacing:-.022em; }
h1 span { display:block; width:max-content; }
h1 .big { font-size:78px; font-weight:800; line-height:1.06; margin-top:2px; letter-spacing:-.03em; color:var(--acc); }
h2 { position:absolute; left:56px; top:56px; font-size:33px; font-weight:700; letter-spacing:-.012em; line-height:1.1; white-space:nowrap; }
h3 { font-size:20px; font-weight:700; line-height:1.2; }
h4 { font-size:17px; font-weight:700; }
p { font-size:15.5px; line-height:1.4; }
.src { position:absolute; right:56px; top:72px; font-size:13.5px; color:var(--sec); }
.brand { position:absolute; left:64px; top:124px; display:flex; align-items:center; gap:16px; }
.brand b { font-family:var(--display); font-size:50px; font-weight:800; letter-spacing:-.03em; line-height:1; }
.credits { position:absolute; left:64px; right:64px; bottom:44px; display:flex; justify-content:space-between; align-items:flex-end; border-top:2px solid var(--ink); padding-top:14px; }
.credits h5 { font-size:14px; font-weight:600; color:var(--acc); margin-bottom:6px; }
.credits ul { display:flex; gap:34px; }
.credits li { font-size:18px; font-weight:600; }
h2.plan-title { left:660px; top:92px; font-size:48px; }
.plan { position:absolute; left:660px; top:184px; width:564px; }
.plan li { display:flex; align-items:center; gap:18px; height:70px; border-top:1px solid var(--line); font-size:20px; font-weight:600; }
.plan li b { width:42px; height:42px; display:flex; align-items:center; justify-content:center; background:var(--acc); color:#fff; border-radius:3px; font-size:18px; font-family:var(--display); }
.center { position:absolute; inset:0; display:flex; flex-direction:column; align-items:center; justify-content:center; text-align:center; padding:0 120px; }
.center h2 { position:static; font-size:58px; white-space:normal; }
.center p { font-size:23px; line-height:1.5; max-width:900px; margin-top:28px; }
.explain { display:flex; align-items:center; background:var(--pale); border-inline-start:6px solid var(--acc); border-radius:3px; padding:0 22px; padding-inline-end:70px; }
.explain p { font-size:16.5px; line-height:1.5; }
.panel { background:var(--card); border:1px solid var(--line); border-radius:4px; padding:16px 19px; }
.panel p { color:var(--sec); margin-top:4px; }
.num,.panel .num { font-family:var(--display); font-size:34px; font-weight:700; letter-spacing:-.02em; color:var(--acc); }
.facts { margin-top:10px; }
.facts li { font-size:15px; line-height:1.42; color:var(--sec); padding:9px 0; border-top:1px solid var(--line); }
.facts b { color:var(--ink); }
.use { background:var(--pale); padding:14px 16px; border-radius:4px; }
.use p { font-size:14.5px; margin-top:5px; }
.petrol { background:var(--deep); color:#fff; padding:26px 28px; border-radius:4px; }
.petrol li { font-size:15.5px; line-height:1.35; padding:8px 0; border-top:1px solid var(--softline); }
.petrol .word { font-family:var(--display); font-size:68px; font-weight:800; line-height:1; letter-spacing:-.04em; }
.petrol .def { font-size:18px; line-height:1.5; margin-top:16px; padding-top:16px; border-top:1px solid var(--softline); }
.sig { border-top:4px solid var(--acc); padding-top:12px; }
.sig h3 { font-size:26px; margin-bottom:6px; }
.sig p { color:var(--sec); }
.term { background:var(--ink); color:#e8eef2; padding:16px 18px; border-radius:4px; }
.term pre { font-size:13.5px; line-height:1.8; white-space:pre; }
.term b { font-weight:600; color:#9cc6f7; }
.term i { font-style:normal; color:#a9b6c3; }
.case-file { display:flex; flex-direction:column; border:1px solid var(--line); border-radius:4px; overflow:hidden; background:var(--card); }
.case-file .top { background:var(--deep); color:#fff; height:226px; padding:20px 14px 0; }
.case-file .top h3 { font-size:25px; margin:0 4px 12px; }
.case-file .body { padding:16px 18px; flex:1; display:flex; flex-direction:column; }
.case-file li { font-size:15px; line-height:1.35; color:var(--sec); padding:7px 0; border-top:1px solid var(--line); }
.case-file ul { margin-top:10px; }
.case-file .tool { margin-top:auto; border-top:2px solid var(--ink); padding-top:9px; font-weight:600; font-size:13.5px; color:var(--acc); }
.lane { display:grid; grid-template-columns:270px 250px 372px 1fr; align-items:center; column-gap:18px; background:var(--card); border:1px solid var(--line); border-radius:4px; padding-inline-end:12px; overflow:hidden; }
.lane .name { align-self:stretch; display:flex; align-items:center; gap:12px; background:var(--deep); color:#fff; padding:0 16px; }
.lane .name h3 { font-size:16.5px; line-height:1.25; }
.lane p { font-size:14.5px; }
.lane .ans { font-weight:500; }
.lane .tool { font-size:13.5px; font-weight:600; color:var(--acc); }
.layer { display:grid; grid-template-columns:8px 196px 1fr; align-items:center; column-gap:18px; background:var(--card); border:1px solid var(--line); border-radius:4px; overflow:hidden; }
.layer i { align-self:stretch; background:var(--acc); }
.layer h3 { font-size:17px; }
.layer p { font-size:14px; color:var(--sec); margin-top:2px; }
.pagination { position:absolute; right:12px; bottom:12px; padding:5px 8px; border:1px solid var(--line); border-radius:2px; background:rgba(255,255,255,.88); color:var(--sec); font-family:var(--mono); font-size:13px; font-variant-numeric:tabular-nums; }

/* motion. The resting state is always the finished picture, so nothing can stay blank. */
.active .a { animation:rise .6s cubic-bezier(.2,.7,.2,1) var(--d,0s) backwards; }
@keyframes rise { from { opacity:0; transform:translateY(12px); } }
.active .up { animation:drop .7s cubic-bezier(.2,.8,.2,1) var(--d,0s) backwards; }
@keyframes drop { from { opacity:0; transform:translateY(-34px); } }
.active .late { animation:fadein .3s var(--d,0s) backwards; }
@keyframes fadein { from { opacity:0; } }
.active .fly { animation:fly .8s cubic-bezier(.3,.6,.4,1) var(--d,0s) backwards; }
@keyframes fly { from { opacity:0; transform:translateX(-40px); } }
.grow,.rise { transform-box:fill-box; }
.grow { transform-origin:left; }
.rise { transform-origin:bottom; }
.active .grow { animation:growx .8s cubic-bezier(.2,.7,.2,1) var(--d,0s) backwards; }
.active .rise { animation:growy .6s cubic-bezier(.2,.7,.2,1) var(--d,0s) backwards; }
@keyframes growx { from { transform:scaleX(0); } }
@keyframes growy { from { transform:scaleY(0); } }
.draw { stroke-dasharray:1; }
.active .draw { animation:draw var(--t,1.2s) ease var(--d,.4s) backwards; }
@keyframes draw { from { stroke-dashoffset:1; } }
.flow { stroke-dasharray:3 17; }
.active .flow { animation:march 1s linear infinite; }
@keyframes march { to { stroke-dashoffset:-40; } }
.active .pulsebox { animation:aim 1.4s ease-in-out 2.4s infinite; }
@keyframes aim { 50% { opacity:.25; } }

/* speaker notes */
#notes { width:340px; flex:none; background:var(--card); border-inline-start:1px solid var(--line); padding:20px; overflow-y:auto; }
#notes[hidden] { display:none; }
#notes h5 { font-size:13px; text-transform:uppercase; letter-spacing:.08em; color:var(--acc); }
#notes h6 { font-size:18px; margin:6px 0 8px; }
#notes li { font-size:15px; line-height:1.5; padding:9px 0; border-top:1px solid var(--line); }
#next-title { margin-top:18px; font-size:13px; color:var(--sec); }
@media (max-width:760px) { #work { flex-direction:column; } #notes { width:100%; max-height:45%; border:0; border-top:1px solid var(--line); } }
@media (prefers-reduced-motion:reduce) {
  .slide { transition:none !important; transform:none !important; }
  .active * { animation-duration:.01s !important; animation-delay:0s !important; animation-iteration-count:1 !important; }
  .packet { display:none; }
}
@media print {
  @page { size:1280px 720px; margin:0; }
  * { -webkit-print-color-adjust:exact; print-color-adjust:exact; }
  html,body { overflow:visible; height:auto; background:#fff; }
  #app,#work,#viewport { display:block; height:auto; overflow:visible; }
  #notes { display:none !important; }
  #stage { position:static; transform:none !important; height:auto; overflow:visible; }
  .slide { position:relative; width:1280px; height:720px; opacity:1 !important; visibility:visible !important; transform:none !important; break-after:page; }
  .slide * { animation:none !important; }
}
</style>
</head>
<body>
<div id="app"><div id="work"><main id="viewport"><div id="stage">

<!-- SLIDES. Pattern of a content slide: -->
<section class="slide" aria-label="Short name">
  <ul class="rail"><li class="on">Part 1</li><li>Part 2</li><li>Part 3</li><li>Part 4</li></ul>
  <h2 class="a" style="--d:0s">The title says the conclusion</h2>
  <svg class="art" style="left:56px;top:112px" width="1168" height="372" viewBox="0 0 1168 372" role="img" aria-label="What the drawing shows">
    <path id="s4-a" d="M180 186H900" fill="none" stroke="var(--acc)" stroke-width="2.5" stroke-dasharray="6 5"/>
    <g class="up" style="--d:.2s"><!-- isometric object --></g>
    <rect class="packet" data-path="s4-a" data-dur="2.4" data-off="0" x="-5.5" y="-5.5" width="11" height="11" fill="var(--red)" stroke="#fff" stroke-width="2" opacity="0"/>
  </svg>
  <div class="abs explain a" style="left:56px;top:616px;width:1168px;height:66px;--d:2s"><p><strong>The sentence to remember.</strong> Its consequence.</p></div>
</section>

</div></main>
<aside id="notes" hidden aria-label="Speaker notes"><h5>Speaker notes</h5><h6 id="note-title"></h6><ul id="note-list"></ul><p id="next-title"></p></aside>
</div></div>
<script>
var NOTES = [ /* one entry per slide: {title:"…", notes:["…","…"]} */ ];
var WORDS = { next:"Next: ", end:"End of the presentation", page:"Page " }; /* CHANGE: language */
(function () {
  var slides = Array.prototype.slice.call(document.querySelectorAll(".slide"));
  slides.forEach(function (slide, i) {
    if (i === 0) return;
    var page = document.createElement("div");
    page.className = "pagination";
    page.setAttribute("aria-label", WORDS.page + i + " / " + (slides.length - 1));
    page.textContent = i + " / " + (slides.length - 1);
    slide.appendChild(page);
  });
  var stage = document.getElementById("stage"), viewport = document.getElementById("viewport"), notes = document.getElementById("notes");
  var current = -1, entered = 0;
  function fit() {
    var s = Math.min(viewport.clientWidth / 1280, viewport.clientHeight / 720);
    stage.style.transform = "translate(-50%,-50%) scale(" + Math.max(s, 0.1) + ")";
  }
  function show(i) {
    i = Math.max(0, Math.min(slides.length - 1, i));
    if (i === current) return;
    slides.forEach(function (s, k) {
      s.classList.toggle("active", k === i);
      s.classList.toggle("past", k < i);
      s.setAttribute("aria-hidden", k === i ? "false" : "true");
    });
    current = i;
    entered = performance.now();
    slides[i].querySelectorAll(".packet").forEach(function (p) { p.setAttribute("opacity", "0"); });
    var note = NOTES[i] || { title: slides[i].getAttribute("aria-label") || "", notes: [] };
    document.getElementById("note-title").textContent = i + 1 + ". " + note.title;
    var list = document.getElementById("note-list");
    list.textContent = "";
    note.notes.forEach(function (t) { var li = document.createElement("li"); li.textContent = t; list.appendChild(li); });
    document.getElementById("next-title").textContent = NOTES[i + 1] ? WORDS.next + NOTES[i + 1].title : WORDS.end;
    try { history.replaceState(null, "", "#" + (i + 1)); } catch (e) {}
  }
  function setNotes(open) { notes.hidden = !open; fit(); }
  /* small squares that travel along SVG paths, restarted each time a slide is entered */
  function tick(now) {
    var slide = slides[current], t = (now - entered) / 1000;
    slide.querySelectorAll(".packet").forEach(function (p) {
      var path = slide.querySelector("#" + p.getAttribute("data-path"));
      if (!path || t < 0.9) return;
      var f = ((t - 0.9) / +p.getAttribute("data-dur") + +p.getAttribute("data-off")) % 1;
      var pt = path.getPointAtLength(f * path.getTotalLength());
      p.setAttribute("transform", "translate(" + pt.x + " " + pt.y + ")");
      p.setAttribute("opacity", "1");
    });
    requestAnimationFrame(tick);
  }
  function fullscreen() {
    if (document.fullscreenElement) document.exitFullscreen();
    else if (document.documentElement.requestFullscreen) document.documentElement.requestFullscreen();
  }
  document.addEventListener("keydown", function (e) {
    if (e.ctrlKey || e.metaKey || e.altKey) return;
    if (e.target.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(e.target.tagName)) return;
    var k = e.key;
    if (k === "ArrowRight" || k === "PageDown" || (k === " " && !e.shiftKey)) { e.preventDefault(); show(current + 1); }
    else if (k === "ArrowLeft" || k === "PageUp" || (k === " " && e.shiftKey)) { e.preventDefault(); show(current - 1); }
    else if (k === "Home") { e.preventDefault(); show(0); }
    else if (k === "End") { e.preventDefault(); show(slides.length - 1); }
    else if (k === "n" || k === "N") setNotes(notes.hidden);
    else if (k === "f" || k === "F") fullscreen();
  });
  var x0 = null;
  viewport.addEventListener("touchstart", function (e) { x0 = e.touches[0].clientX; }, { passive: true });
  viewport.addEventListener("touchend", function (e) {
    if (x0 === null) return;
    var dx = e.changedTouches[0].clientX - x0;
    x0 = null;
    if (Math.abs(dx) > 40) show(current + (dx < 0 ? 1 : -1));
  }, { passive: true });
  window.addEventListener("resize", fit);
  window.addEventListener("hashchange", function () { var n = parseInt(location.hash.slice(1), 10); if (n) show(n - 1); });
  fit();
  var start = parseInt(location.hash.slice(1), 10);
  requestAnimationFrame(function () { show(start ? start - 1 : 0); requestAnimationFrame(tick); });
})();
</script>
</body>
</html>
```

# 9. Check before you give it to me

If you can open a browser, take a screenshot of EVERY slide after 4 seconds at 1280 × 720 and look at it. If you cannot, check the coordinates by calculation. Correct everything you find:

- No text leaves its box, touches an edge or covers another element. In SVG, estimate the width as 0.55 × font size × number of characters.
- Every `data-path` has its path in the same slide, and every `id` is unique in the file (prefix `s<slide number>-`).
- `NOTES` has exactly as many entries as there are slides.
- Bars, squares and percentages match the numbers written next to them.
- No layout twice in a row, no placeholder, no invented fact, no word from another project.
- The arrow keys, N (notes), F (full screen) and printing to PDF work.

Then tell me in a few lines: the assumptions you made, the figures I must verify, and the three slides that deserve rehearsal.
