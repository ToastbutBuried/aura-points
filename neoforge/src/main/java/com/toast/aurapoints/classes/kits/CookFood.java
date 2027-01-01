package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.HoneyBottleItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.Tags;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** What may go into the pot and what comes out. Both sides use it, so a click is only taken for food the pot takes. */
public final class CookFood {
	private CookFood() {
	}

	public static final int MEAT = 0, FISH = 1, VEG = 2, SWEET = 3, PRANK = 4;

	private static final Map<Class<?>, Boolean> SPECIAL = new ConcurrentHashMap<>();

	/** Null = the pot takes it. "" = no food at all. Else why not. */
	@Nullable
	public static String refuse(ItemStack s, Player p) {
		FoodProperties f = s.isEmpty() ? null : s.getFoodProperties(p);
		if (f == null) return "";
		// its own data (a stew with a secret, a named steak, a quest item) or its own code on eating: hands off
		if (!s.getComponentsPatch().isEmpty() || BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace().equals("aurapoints") || special(s.getItem())) return "Too special for the pot";
		if (!f.effects().isEmpty() && !rotten(s) && !s.is(Tags.Items.FOODS_RAW_MEAT)) return "Too special for the pot";
		return null;
	}

	/** Items that do something of their own when they are eaten. The honey bottle only gives its bottle back; so do we. */
	private static boolean special(Item item) {
		if (item.getClass() == HoneyBottleItem.class) return false;
		return SPECIAL.computeIfAbsent(item.getClass(), c -> {
			for (Class<?> k = c; k != null && k != Item.class; k = k.getSuperclass()) {
				try {
					k.getDeclaredMethod("finishUsingItem", ItemStack.class, Level.class, LivingEntity.class);
					return true;
				} catch (NoSuchMethodException ignored) {
					// not here
				} catch (LinkageError | RuntimeException e) {
					return true;
				}
			}
			return false;
		});
	}

	private static boolean rotten(ItemStack s) {
		return s.is(Items.ROTTEN_FLESH) || s.is(Items.SPIDER_EYE) || s.is(Items.POISONOUS_POTATO) || s.is(Items.PUFFERFISH) || s.is(Tags.Items.FOODS_FOOD_POISONING) && !s.is(Tags.Items.FOODS_RAW_MEAT) && !s.is(Items.CHICKEN);
	}

	/** Which of the five it is. Only ask for what {@link #refuse} lets through. */
	public static int kind(ItemStack s) {
		if (rotten(s)) return PRANK;
		if (s.is(Tags.Items.FOODS_RAW_MEAT) || s.is(Tags.Items.FOODS_COOKED_MEAT) || s.is(Items.RABBIT_STEW)) return MEAT;
		if (s.is(Tags.Items.FOODS_RAW_FISH) || s.is(Tags.Items.FOODS_COOKED_FISH)) return FISH;
		if (s.is(Tags.Items.FOODS_FRUIT) || s.is(Tags.Items.FOODS_BERRY) || s.is(Tags.Items.FOODS_COOKIE) || s.is(Tags.Items.FOODS_PIE) || s.is(Tags.Items.FOODS_CANDY) || s.is(Items.HONEY_BOTTLE)) return SWEET;
		if (s.is(Tags.Items.FOODS_VEGETABLE) || s.is(Tags.Items.FOODS_BREAD) || s.is(Tags.Items.FOODS_SOUP)) return VEG;
		// food of other mods without tags: by its name, and what is left is some kind of greens
		String name = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
		for (String w : List.of("beef", "pork", "steak", "bacon", "ham", "sausage", "chicken", "mutton", "meat", "venison", "burger", "rib")) if (name.contains(w)) return MEAT;
		for (String w : List.of("fish", "salmon", "cod", "shrimp", "crab", "tuna", "squid", "sushi")) if (name.contains(w)) return FISH;
		for (String w : List.of("pie", "cake", "cookie", "candy", "sweet", "berry", "berries", "honey", "sugar", "chocolate", "jam", "ice_cream", "tart", "apple", "melon")) if (name.contains(w)) return SWEET;
		return VEG;
	}

	/** Raw food that a campfire cooks by itself: without sneaking the fire gets it, as for everybody. */
	public static boolean raw(ItemStack s, Level level) {
		return !s.isEmpty() && level.getRecipeManager().getRecipeFor(RecipeType.CAMPFIRE_COOKING, new SingleRecipeInput(s), level).isPresent();
	}

	/** The bowl or bottle that is left over. */
	static ItemStack rest(ItemStack piece, Player p) {
		FoodProperties f = piece.getFoodProperties(p);
		if (f != null && f.usingConvertsTo().isPresent()) return f.usingConvertsTo().get().copy();
		return piece.hasCraftingRemainingItem() ? piece.getCraftingRemainingItem() : ItemStack.EMPTY;
	}

	// ---- dishes

	/** How many pieces of each kind, and what they were worth as food. */
	record Dish(int[] n, int nutrition, float saturation) {
		boolean prank() {
			return n[PRANK] > 0;
		}

		/** A bit per kind: the dish it is, whatever the amounts. */
		int mask() {
			int m = 0;
			for (int i = 0; i < n.length; i++) if (n[i] > 0) m |= 1 << i;
			return m;
		}

		String label() {
			return name(mask());
		}

		boolean special() {
			return CookFood.special(mask());
		}

		CompoundTag save() {
			CompoundTag t = new CompoundTag();
			t.putIntArray("n", n);
			t.putInt("f", nutrition);
			t.putFloat("s", saturation);
			return t;
		}

		static Dish load(CompoundTag t) {
			int[] n = new int[5], was = t.getIntArray("n");
			System.arraycopy(was, 0, n, 0, Math.min(5, was.length));
			return new Dish(n, t.getInt("f"), t.getFloat("s"));
		}
	}

	/** The signature dish: one of everything that is good. */
	static boolean special(int mask) {
		return mask == (M | F | V | S);
	}

	/** Three of the four good kinds are in: the one that is not. Else -1. */
	static int missing(int mask) {
		int not = ~mask & (M | F | V | S);
		return mask < 16 && Integer.bitCount(not) == 1 ? Integer.numberOfTrailingZeros(not) : -1;
	}

	/** Every dish there is, in the order of the book: {mask, name, what it looks like}. */
	private record Entry(int mask, String name, Item icon) {
	}

	private static final int M = 1, F = 2, V = 4, S = 8;
	private static final List<Entry> BOOK = List.of(
			new Entry(M, "Campfire Roast", Items.COOKED_BEEF), new Entry(F, "Fish Fry", Items.COOKED_COD), new Entry(V, "Garden Soup", Items.BEETROOT_SOUP), new Entry(S, "Sweet Pie", Items.PUMPKIN_PIE),
			new Entry(M | F, "Surf and Turf", Items.COOKED_SALMON), new Entry(M | V, "Hunter's Stew", Items.RABBIT_STEW), new Entry(M | S, "Honey Ribs", Items.COOKED_PORKCHOP), new Entry(F | V, "Fisher's Pot", Items.SUSPICIOUS_STEW),
			new Entry(F | S, "Sweet and Sour Fish", Items.TROPICAL_FISH), new Entry(V | S, "Harvest Bowl", Items.MUSHROOM_STEW), new Entry(M | F | V, "Full Camp Stew", Items.RABBIT_STEW), new Entry(M | F | S, "Odd Couple", Items.COOKED_CHICKEN),
			new Entry(M | V | S, "Sunday Dinner", Items.COOKED_MUTTON), new Entry(F | V | S, "Island Bowl", Items.MUSHROOM_STEW), new Entry(M | F | V | S, "Chef's Special", Items.RABBIT_STEW), new Entry(16, "Regret Stew", Items.SUSPICIOUS_STEW));

	private static Entry entry(int mask) {
		for (Entry e : BOOK) if (e.mask == mask) return e;
		return BOOK.get(0);
	}

	static String name(int mask) {
		return entry(mask).name;
	}

	static Item icon(int mask) {
		return entry(mask).icon;
	}

	static List<Integer> book() {
		return BOOK.stream().map(Entry::mask).toList();
	}

	/** What the book says about a dish nobody has cooked yet. Only one is worth a hint. */
	static String hint(int mask) {
		return special(mask) ? "A full pot, and one kind still missing" : "";
	}

	/** "meat + fish: stronger hits, faster" for the recipe book. */
	static String recipe(int mask) {
		if (special(mask)) return "all four kinds: a bit of everything, longer" + (AuraConfig.COOK_SPECIAL_HEARTS > 0 ? ", " + AuraConfig.COOK_SPECIAL_HEARTS + " extra hearts" : "");
		String[] what = {"meat", "fish", "vegetables", "something sweet", "something rotten"}, does = {"stronger hits", "faster", "healing", "higher jumps", "sick and slow"};
		StringBuilder a = new StringBuilder(), b = new StringBuilder();
		for (int i = 0; i < 5; i++) {
			if ((mask >> i & 1) == 0) continue;
			a.append(a.isEmpty() ? "" : " + ").append(what[i]);
			b.append(b.isEmpty() ? "" : ", ").append(does[i]);
		}
		return a + ": " + b;
	}
}
