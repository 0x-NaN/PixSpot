const get = (id) => document.getElementById(id);
const [room, wall, desk, chair, prop, activity, slot, apply, reset, search, pack, category, catalog, count] =
  ["room", "wall", "desk", "chair", "prop", "activity", "slot", "apply", "reset", "search", "pack", "category", "catalog", "count"].map(get);
const tabletop = new Map(["desk-left", "desk-center", "desk-right"].map(key => [key, get(key)]));
const clearSlot = get("clear-slot");
const avatar = get("avatar");
const avatarColor = get("avatar-color");
const avatarAccessory = get("avatar-accessory");
const openDesk = get("open-desk");
const deskDialog = get("desk-dialog");
const deskButtons = [...deskDialog.querySelectorAll("[data-slot]")];
const deskPlace = get("desk-place");
const deskRemove = get("desk-remove");
const deskStatus = get("desk-status");
let deskCursor = 0;

const labels = { "cozy-demo": "Cozy Interior Demo", "cozy-interior": "Cozy Interior", "dev-essentials": "Dev Essentials", antarcticbees: "Antarcticbees", "rubber-studio": "Rubber Studio", "imersa-office": "Imersa Office" };
const defaults = { floor: "tiles/floor_wood.png", wall: "tiles/wall_lower.png", desk: "objects/desk.png", chair: "objects/chair_office_down.png", prop: "objects/plant_big.png" };
const slots = { Floors: "floor", Walls: "wall", Chairs: "chair", "Desks & tables": "desk" };
const url = (asset) => new URL(asset.path, location.href).href;
let entries = [];
let selected;
let mode = "idle";

function setMode(next) {
  mode = next;
  room.dataset.mode = mode;
  chair.setAttribute("aria-pressed", String(mode === "sitting"));
  desk.setAttribute("aria-pressed", String(mode === "working"));
  chair.querySelector("span").textContent = mode === "sitting" ? "Stand up" : "Sit down";
  desk.querySelector("span").textContent = mode === "working" ? "Stop working" : "Use desk";
  activity.textContent = { idle: "Select the chair to sit, or the desk to start working.", sitting: "Seated at the chair.", working: "Working at the desk." }[mode];
}

function place(asset, target) {
  if (!asset) return;
  const surface = tabletop.get(target);
  if (surface) {
    setPropImage(surface.querySelector("img"), asset);
    surface.hidden = false;
    updateClearSlot();
  } else if (target === "floor" || target === "wall") {
    (target === "floor" ? room : wall).style.backgroundImage = `url("${url(asset)}")`;
  } else if (target === "prop") {
    setPropImage(prop, asset);
    prop.hidden = false;
  } else {
    (target === "desk" ? desk : chair).querySelector("img").src = url(asset);
  }
}

function setPropImage(image, asset) {
  image.src = url(asset);
  image.alt = asset.label;
  image.classList.toggle("candle-flicker", /\bcandles?\b/i.test(asset.label));
}

function clearTabletop(surface) {
  surface.hidden = true;
  const image = surface.querySelector("img");
  image.removeAttribute("src");
  image.alt = "";
  image.classList.remove("candle-flicker");
}

function updateClearSlot() {
  const surface = tabletop.get(slot.value);
  clearSlot.hidden = !surface || surface.hidden;
}

function updateAvatar() {
  const color = avatarColor.value.toLowerCase();
  const accessory = avatarAccessory.value.toLowerCase();
  avatar.src = `/avatars/${color}-${accessory}.webp`;
}

function refreshDesk() {
  deskButtons.forEach((button, index) => {
    const source = tabletop.get(button.dataset.slot).querySelector("img");
    const image = button.querySelector("img");
    const src = source.getAttribute("src");
    image.hidden = !src;
    if (src) image.src = src;
    else image.removeAttribute("src");
    image.alt = source.alt;
    image.classList.toggle("candle-flicker", source.classList.contains("candle-flicker"));
    button.setAttribute("aria-pressed", String(index === deskCursor));
    button.tabIndex = index === deskCursor ? 0 : -1;
  });
  deskPlace.disabled = !selected;
  deskRemove.disabled = tabletop.get(deskButtons[deskCursor].dataset.slot).hidden;
  get("desk-selected").textContent = selected ? `Selected asset: ${selected.label}` : "Select an asset in the catalog first.";
}

function applyDeskSelection() {
  if (!selected) return;
  place(selected, deskButtons[deskCursor].dataset.slot);
  refreshDesk();
  deskStatus.textContent = `Placed ${selected.label} in the ${deskButtons[deskCursor].textContent.trim().toLowerCase()} slot.`;
}

function select(asset, button) {
  selected = asset;
  catalog.querySelector('[aria-pressed="true"]')?.setAttribute("aria-pressed", "false");
  button?.setAttribute("aria-pressed", "true");
  get("selected-image").src = url(asset);
  get("selected-image").alt = asset.label;
  get("selected-name").textContent = asset.label;
  get("selected-details").textContent = `${labels[asset.pack]} · ${asset.width} × ${asset.height} px`;
  slot.value = slots[asset.category] ?? "prop";
  updateClearSlot();
  apply.disabled = false;
}

function renderCatalog() {
  const term = search.value.trim().toLowerCase();
  const filtered = entries.filter((asset) => (!pack.value || asset.pack === pack.value)
    && (!category.value || asset.category === category.value)
    && `${asset.label} ${labels[asset.pack]}`.toLowerCase().includes(term));
  count.textContent = filtered.length ? `${filtered.length} of ${entries.length} images` : "No images match these filters.";
  const cards = document.createDocumentFragment();
  for (const asset of filtered) {
    const button = document.createElement("button");
    const image = document.createElement("img");
    const label = document.createElement("span");
    const size = document.createElement("small");
    button.type = "button";
    button.title = `${labels[asset.pack]} · ${asset.source.split("/").at(-1)}`;
    button.setAttribute("aria-pressed", String(asset === selected));
    image.loading = "lazy";
    image.src = url(asset);
    image.alt = "";
    label.textContent = asset.label;
    size.textContent = `${asset.width} × ${asset.height}`;
    button.append(image, label, size);
    button.addEventListener("click", () => select(asset, button));
    cards.append(button);
  }
  catalog.replaceChildren(cards);
}

function resetRoom() {
  for (const [target, path] of Object.entries(defaults)) {
    place(entries.find((asset) => asset.pack === "rubber-studio" && asset.source === path), target);
  }
  tabletop.forEach(clearTabletop);
  updateClearSlot();
  avatarColor.selectedIndex = 0;
  avatarAccessory.selectedIndex = 0;
  updateAvatar();
  setMode("idle");
}

chair.addEventListener("click", () => setMode(mode === "sitting" ? "idle" : "sitting"));
desk.addEventListener("click", () => setMode(mode === "working" ? "idle" : "working"));
reset.addEventListener("click", resetRoom);
slot.addEventListener("change", updateClearSlot);
clearSlot.addEventListener("click", () => {
  const surface = tabletop.get(slot.value);
  if (!surface || surface.hidden) return;
  clearTabletop(surface);
  updateClearSlot();
  apply.focus();
  activity.textContent = `${slot.selectedOptions[0].textContent} is clear.`;
});
openDesk.addEventListener("click", () => {
  deskCursor = 0;
  deskStatus.textContent = "";
  refreshDesk();
  room.classList.add("desk-focused");
  deskDialog.showModal();
  deskButtons[deskCursor].focus();
});
deskDialog.addEventListener("close", () => {
  room.classList.remove("desk-focused");
  openDesk.focus();
});
deskButtons.forEach((button, index) => {
  button.addEventListener("click", () => { deskCursor = index; refreshDesk(); });
  button.addEventListener("keydown", event => {
    const key = event.key.toLowerCase();
    if (event.ctrlKey || event.altKey || event.metaKey) return;
    if (key === "enter") {
      event.preventDefault();
      if (!event.repeat) applyDeskSelection();
      return;
    }
    const delta = ["a", "w", "arrowleft", "arrowup"].includes(key) ? -1
      : ["d", "s", "arrowright", "arrowdown"].includes(key) ? 1 : 0;
    if (!delta) return;
    event.preventDefault();
    deskCursor = (index + delta + deskButtons.length) % deskButtons.length;
    refreshDesk();
    deskButtons[deskCursor].focus();
  });
});
deskPlace.addEventListener("click", applyDeskSelection);
deskRemove.addEventListener("click", () => {
  clearTabletop(tabletop.get(deskButtons[deskCursor].dataset.slot));
  updateClearSlot();
  refreshDesk();
  deskButtons[deskCursor].focus();
  deskStatus.textContent = "Slot cleared.";
});
avatarColor.addEventListener("change", updateAvatar);
avatarAccessory.addEventListener("change", updateAvatar);
apply.addEventListener("click", () => {
  place(selected, slot.value);
  activity.textContent = `Applied ${selected.label} to the ${slot.selectedOptions[0].textContent.toLowerCase()}.`;
});
search.addEventListener("input", renderCatalog);
pack.addEventListener("change", renderCatalog);
category.addEventListener("change", renderCatalog);

try {
  const response = await fetch("./catalog.json");
  if (!response.ok) throw new Error(`Catalog returned ${response.status}`);
  entries = await response.json();
  for (const [key, label] of Object.entries(labels)) pack.add(new Option(label, key));
  for (const name of [...new Set(entries.map((asset) => asset.category))].sort()) category.add(new Option(name, name));
  resetRoom();
  reset.disabled = false;
  openDesk.disabled = !entries.length;
  if (entries.length) select(entries.find(asset => asset.label === "candle") ?? entries[0]);
  renderCatalog();
} catch {
  get("selected-name").textContent = "Catalog unavailable";
  count.textContent = "Run python assets/prepare_sprites.py from the workspace, then reload.";
}
