package com.evoled.printcraft.client.screen;

import com.evoled.printcraft.PrintCraft;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The PrintCraft Manual. Chapters come from {@code assets/printcraft/guide/<language>.json} (falling back
 * to en_us), so the book grows by editing that file:
 * <pre>
 * {"chapters": [{"title": "...", "icon": "printcraft:pro_printer",
 *                "pages": [{"items": ["printcraft:ams"], "text": "# Heading\nBody text\n- bullet"}]}]}
 * </pre>
 * Lines starting with "# " are headings, "- " are bullets; blank lines separate paragraphs.
 */
public class GuideScreen extends Screen {
    private static final int W = 320, H = 210, SIDEBAR = 104;
    private static final int PAPER = 0xFFF3ECDA, PAPER_EDGE = 0xFFD8CBA8, INK = 0xFF3A3328, HEADING = 0xFF8A4B1C,
            SIDE = 0xFF2B2E34, SIDE_SEL = 0xFF3E7A4E;

    private record Page(List<ItemStack> items, String text, @org.jetbrains.annotations.Nullable RecipeView recipe) {
        Page(List<ItemStack> items, String text) {
            this(items, text, null);
        }
    }

    /**
     * A recipe drawn on a page: up to 9 input slots (each cycling through its accepted items), the
     * result, and where it's made.
     */
    private record RecipeView(List<List<ItemStack>> grid, int width, ItemStack result, String station) {
    }

    private record Chapter(String title, ItemStack icon, List<Page> pages) {
    }

    private static int lastChapter, lastPage;
    private final List<Chapter> chapters = new ArrayList<>();
    private int chapter, page, listScroll;
    private List<FormattedCharSequence> lines = List.of();
    private List<Integer> lineColors = List.of();

    public GuideScreen() {
        super(Component.translatable("item.printcraft.guide_book"));
    }

    @Override
    protected void init() {
        super.init();
        if (chapters.isEmpty()) {
            load();
            chapter = Math.min(lastChapter, Math.max(0, chapters.size() - 1));
            page = lastPage;
        }
        layoutPage();
    }

    private void load() {
        String lang = Minecraft.getInstance().getLanguageManager().getSelected().toLowerCase(Locale.ROOT);
        JsonObject root = read(PrintCraft.id("guide/" + lang + ".json"));
        if (root == null) {
            root = read(PrintCraft.id("guide/en_us.json"));
        }
        if (root == null) {
            chapters.add(new Chapter("Missing", new ItemStack(Items.BARRIER),
                    List.of(new Page(List.of(), "The guide file couldn't be read."))));
            return;
        }
        for (JsonElement ce : root.getAsJsonArray("chapters")) {
            JsonObject c = ce.getAsJsonObject();
            List<Page> pages = new ArrayList<>();
            for (JsonElement pe : c.getAsJsonArray("pages")) {
                if (pe.isJsonPrimitive()) {
                    pages.add(new Page(List.of(), pe.getAsString()));
                    continue;
                }
                JsonObject p = pe.getAsJsonObject();
                List<ItemStack> items = new ArrayList<>();
                if (p.has("items")) {
                    JsonArray arr = p.getAsJsonArray("items");
                    for (JsonElement ie : arr) {
                        items.add(stack(ie.getAsString()));
                    }
                }
                pages.add(new Page(items, p.has("text") ? p.get("text").getAsString() : ""));
            }
            chapters.add(new Chapter(c.get("title").getAsString(), stack(c.has("icon") ? c.get("icon").getAsString() : ""), pages));
        }
        addRecipeChapter();
    }

    /** Every PrintCraft recipe the game knows, one per page, plus examples of the special ones. */
    private void addRecipeChapter() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        net.minecraft.core.RegistryAccess access = mc.level.registryAccess();
        List<Page> pages = new ArrayList<>();
        for (net.minecraft.world.item.crafting.RecipeHolder<?> holder : mc.level.getRecipeManager().getRecipes()) {
            net.minecraft.world.item.crafting.Recipe<?> r = holder.value();
            ItemStack out = r.getResultItem(access);
            if (out.isEmpty() || !PrintCraft.MOD_ID.equals(BuiltInRegistries.ITEM.getKey(out.getItem()).getNamespace())) {
                continue;
            }
            List<List<ItemStack>> grid = new ArrayList<>();
            int width = 3;
            String station;
            if (r instanceof net.minecraft.world.item.crafting.ShapedRecipe shaped) {
                width = shaped.getWidth();
                station = "printcraft.guide.station.crafting";
            } else if (r instanceof net.minecraft.world.item.crafting.BlastingRecipe) {
                width = 1;
                station = "printcraft.guide.station.blasting";
            } else if (r instanceof net.minecraft.world.item.crafting.AbstractCookingRecipe) {
                width = 1;
                station = "printcraft.guide.station.smelting";
            } else {
                station = "printcraft.guide.station.crafting_shapeless";
            }
            for (net.minecraft.world.item.crafting.Ingredient in : r.getIngredients()) {
                grid.add(List.of(in.getItems()));
            }
            if (grid.isEmpty()) {
                continue;
            }
            pages.add(new Page(List.of(), "", new RecipeView(grid, width, out, station)));
        }
        // filament infusion is worked out in code: show what it does with a few examples
        ItemStack pla = new ItemStack(com.evoled.printcraft.common.ModContent.SPOOLS.get(com.evoled.printcraft.common.FilamentMaterial.PLA));
        ItemStack glowPla = pla.copy();
        glowPla.set(com.evoled.printcraft.common.ModContent.GLOW, true);
        String infuse = "printcraft.guide.station.infusion";
        pages.add(new Page(List.of(), "", new RecipeView(List.of(List.of(pla),
                List.of(new ItemStack(Items.IRON_INGOT), new ItemStack(Items.COPPER_INGOT), new ItemStack(Items.GOLD_INGOT))), 3,
                new ItemStack(com.evoled.printcraft.common.ModContent.SPOOLS.get(com.evoled.printcraft.common.FilamentMaterial.METAL)), infuse)));
        pages.add(new Page(List.of(), "", new RecipeView(List.of(List.of(pla),
                List.of(new ItemStack(Items.AMETHYST_SHARD), new ItemStack(Items.EMERALD), new ItemStack(Items.QUARTZ))), 3,
                new ItemStack(com.evoled.printcraft.common.ModContent.SPOOLS.get(com.evoled.printcraft.common.FilamentMaterial.MINERAL)), infuse)));
        pages.add(new Page(List.of(), "", new RecipeView(List.of(
                List.of(new ItemStack(com.evoled.printcraft.common.ModContent.SPOOLS.get(com.evoled.printcraft.common.FilamentMaterial.PETG))),
                List.of(new ItemStack(com.evoled.printcraft.common.ModContent.CARBON_FIBRE))), 3,
                new ItemStack(com.evoled.printcraft.common.ModContent.SPOOLS.get(com.evoled.printcraft.common.FilamentMaterial.CARBON)), infuse)));
        pages.add(new Page(List.of(), "", new RecipeView(List.of(List.of(pla),
                List.of(new ItemStack(com.evoled.printcraft.common.ModContent.GLOW_POWDER), new ItemStack(Items.GLOW_INK_SAC))), 3,
                glowPla, infuse)));
        pages.sort(java.util.Comparator.comparing(p -> p.recipe().result().getHoverName().getString()));
        if (!pages.isEmpty()) {
            chapters.add(new Chapter(Component.translatable("printcraft.guide.recipes").getString(),
                    new ItemStack(Items.CRAFTING_TABLE), pages));
        }
    }

    /** The recipe page that makes this item, as {chapter, page}, or null. */
    @org.jetbrains.annotations.Nullable
    private int[] findRecipe(ItemStack item) {
        for (int ci = 0; ci < chapters.size(); ci++) {
            List<Page> ps = chapters.get(ci).pages();
            for (int pi = 0; pi < ps.size(); pi++) {
                RecipeView rv = ps.get(pi).recipe();
                if (rv != null && rv.result().is(item.getItem())) {
                    return new int[]{ci, pi};
                }
            }
        }
        return null;
    }

    /** Hovered item slot on the current page, for clicks. */
    @org.jetbrains.annotations.Nullable
    private ItemStack hovered;

    private static ItemStack cycle(List<ItemStack> options) {
        if (options.isEmpty()) {
            return ItemStack.EMPTY;
        }
        return options.get((int) ((System.currentTimeMillis() / 1000) % options.size()));
    }

    private void slot(GuiGraphics g, ItemStack st, int sx, int sy, int mouseX, int mouseY) {
        g.fill(sx - 1, sy - 1, sx + 17, sy + 17, PAPER_EDGE);
        g.fill(sx, sy, sx + 16, sy + 16, 0xFFE9DFC6);
        if (!st.isEmpty()) {
            g.renderItem(st, sx, sy);
            g.renderItemDecorations(font, st, sx, sy);
            if (mouseX >= sx && mouseX < sx + 16 && mouseY >= sy && mouseY < sy + 16) {
                hovered = st;
            }
        }
    }

    /** Draws a recipe: the grid (or furnace input), an arrow and the result. */
    private void drawRecipe(GuiGraphics g, RecipeView rv, int px, int py, int mouseX, int mouseY) {
        g.drawString(font, rv.result().getHoverName(), px, py, HEADING, false);
        py += 14;
        int gx = px + 4, gy = py;
        if (rv.width() == 1 && rv.grid().size() == 1) {
            slot(g, cycle(rv.grid().get(0)), gx + 18, gy + 18, mouseX, mouseY);
        } else {
            int w = Math.max(1, rv.width());
            for (int i = 0; i < Math.min(9, rv.grid().size()); i++) {
                slot(g, cycle(rv.grid().get(i)), gx + (i % w) * 18, gy + (i / w) * 18, mouseX, mouseY);
            }
        }
        g.drawString(font, "\u2192", gx + 62, gy + 22, INK, false);
        slot(g, rv.result(), gx + 80, gy + 18, mouseX, mouseY);
        g.drawString(font, Component.translatable(rv.station()), px, gy + 60, 0xFF8A7A60, false);
        g.drawString(font, Component.translatable("printcraft.guide.click_item"), px, gy + 72, 0xFFAA9A80, false);
    }

    private static ItemStack stack(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null || !BuiltInRegistries.ITEM.containsKey(rl)) {
            return new ItemStack(Items.PAPER);
        }
        return new ItemStack(BuiltInRegistries.ITEM.get(rl));
    }

    private static JsonObject read(ResourceLocation id) {
        try {
            Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(id);
            if (res.isEmpty()) {
                return null;
            }
            try (Reader r = new InputStreamReader(res.get().open(), StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(r).getAsJsonObject();
            }
        } catch (Exception ex) {
            PrintCraft.LOGGER.warn("Could not read guide {}", id, ex);
            return null;
        }
    }

    private int x0() {
        return (width - W) / 2;
    }

    private int y0() {
        return (height - H) / 2;
    }

    private Page current() {
        Chapter c = chapters.get(chapter);
        page = Math.max(0, Math.min(page, c.pages().size() - 1));
        return c.pages().get(page);
    }

    /** Wraps the current page's text into coloured lines. */
    private void layoutPage() {
        lastChapter = chapter;
        lastPage = page;
        List<FormattedCharSequence> out = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        int textW = W - SIDEBAR - 24;
        for (String raw : current().text().split("\n", -1)) {
            if (raw.startsWith("# ")) {
                for (FormattedCharSequence l : font.split(Component.literal(raw.substring(2)), textW)) {
                    out.add(l);
                    colors.add(HEADING);
                }
            } else if (raw.startsWith("- ")) {
                List<FormattedCharSequence> wrapped = font.split(Component.literal("• " + raw.substring(2)), textW - 6);
                for (FormattedCharSequence l : wrapped) {
                    out.add(l);
                    colors.add(INK);
                }
            } else if (raw.isEmpty()) {
                out.add(FormattedCharSequence.EMPTY);
                colors.add(INK);
            } else {
                for (FormattedCharSequence l : font.split(Component.literal(raw), textW)) {
                    out.add(l);
                    colors.add(INK);
                }
            }
        }
        lines = out;
        lineColors = colors;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int x = x0(), y = y0();
        // book body
        g.fill(x - 3, y - 3, x + W + 3, y + H + 3, 0xFF5A3A22);
        g.fill(x, y, x + SIDEBAR, y + H, SIDE);
        g.fill(x + SIDEBAR, y, x + W, y + H, PAPER);
        g.fill(x + SIDEBAR, y, x + SIDEBAR + 3, y + H, PAPER_EDGE);
        g.drawString(font, Component.translatable("printcraft.guide.title"), x + 6, y + 6, 0xFFE8C547, false);

        // chapter list
        int rows = (H - 24) / 16;
        listScroll = Math.max(0, Math.min(listScroll, Math.max(0, chapters.size() - rows)));
        for (int r = 0; r < rows; r++) {
            int i = listScroll + r;
            if (i >= chapters.size()) {
                break;
            }
            int ry = y + 20 + r * 16;
            boolean hov = mouseX >= x && mouseX < x + SIDEBAR && mouseY >= ry && mouseY < ry + 16;
            if (i == chapter) {
                g.fill(x + 2, ry, x + SIDEBAR - 2, ry + 16, SIDE_SEL);
            } else if (hov) {
                g.fill(x + 2, ry, x + SIDEBAR - 2, ry + 16, 0x30FFFFFF);
            }
            g.renderItem(chapters.get(i).icon(), x + 4, ry);
            g.drawString(font, font.plainSubstrByWidth(chapters.get(i).title(), SIDEBAR - 26), x + 22, ry + 4,
                    i == chapter ? 0xFFFFFFFF : 0xFFC8CCD2, false);
        }
        if (chapters.size() > rows) {
            int track = rows * 16, h = Math.max(10, track * rows / chapters.size());
            int ty = y + 20 + (track - h) * listScroll / Math.max(1, chapters.size() - rows);
            g.fill(x + SIDEBAR - 3, ty, x + SIDEBAR - 1, ty + h, 0xFF6A707C);
        }

        // page
        hovered = null;
        Chapter c = chapters.get(chapter);
        Page p = current();
        int px = x + SIDEBAR + 12, py = y + 8;
        g.drawString(font, c.title(), px, py, HEADING, false);
        py += 13;
        if (p.recipe() != null) {
            drawRecipe(g, p.recipe(), px, py, mouseX, mouseY);
        }
        if (!p.items().isEmpty()) {
            int ix = px;
            for (ItemStack st : p.items()) {
                slot(g, st, ix, py, mouseX, mouseY);
                ix += 20;
            }
            py += 22;
        }
        int maxLines = (y + H - 20 - py) / 10;
        for (int i = 0; i < Math.min(lines.size(), maxLines); i++) {
            g.drawString(font, lines.get(i), px, py + i * 10, lineColors.get(i), false);
        }
        // page turning
        String pg = (page + 1) + " / " + c.pages().size();
        g.drawString(font, pg, x + SIDEBAR + (W - SIDEBAR) / 2 - font.width(pg) / 2, y + H - 14, 0xFF8A7A60, false);
        boolean hasPrev = page > 0 || chapter > 0, hasNext = page < c.pages().size() - 1 || chapter < chapters.size() - 1;
        arrow(g, x + SIDEBAR + 10, y + H - 16, "◀", hasPrev, mouseX, mouseY);
        arrow(g, x + W - 22, y + H - 16, "▶", hasNext, mouseX, mouseY);
        if (hovered != null) {
            g.renderTooltip(font, hovered, mouseX, mouseY);
        }
    }

    private void arrow(GuiGraphics g, int ax, int ay, String s, boolean on, int mouseX, int mouseY) {
        boolean hov = on && mouseX >= ax && mouseX < ax + 12 && mouseY >= ay && mouseY < ay + 12;
        g.drawString(font, s, ax + 2, ay + 2, !on ? 0xFFCFC3A8 : hov ? HEADING : 0xFF6A5A40, false);
    }

    private void turn(int dir) {
        Chapter c = chapters.get(chapter);
        if (dir > 0) {
            if (page < c.pages().size() - 1) {
                page++;
            } else if (chapter < chapters.size() - 1) {
                chapter++;
                page = 0;
            }
        } else {
            if (page > 0) {
                page--;
            } else if (chapter > 0) {
                chapter--;
                page = chapters.get(chapter).pages().size() - 1;
            }
        }
        layoutPage();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int x = x0(), y = y0();
        // clicking an item opens the recipe that makes it
        if (hovered != null) {
            int[] at = findRecipe(hovered);
            if (at != null && (at[0] != chapter || at[1] != page)) {
                chapter = at[0];
                page = at[1];
                layoutPage();
                return true;
            }
        }
        if (mx >= x && mx < x + SIDEBAR && my >= y + 20) {
            int i = listScroll + (int) ((my - y - 20) / 16);
            if (i < chapters.size()) {
                chapter = i;
                page = 0;
                layoutPage();
                return true;
            }
        }
        if (my >= y + H - 16 && my < y + H - 4) {
            if (mx >= x + SIDEBAR + 10 && mx < x + SIDEBAR + 22) {
                turn(-1);
                return true;
            }
            if (mx >= x + W - 22 && mx < x + W - 10) {
                turn(1);
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (mx < x0() + SIDEBAR) {
            listScroll -= (int) Math.signum(sy);
        } else {
            turn(sy < 0 ? 1 : -1);
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 262 || key == 68) { // right / D
            turn(1);
            return true;
        }
        if (key == 263 || key == 65) { // left / A
            turn(-1);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
