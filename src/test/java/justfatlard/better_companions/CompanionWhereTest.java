package justfatlard.better_companions;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CompanionWhereTest {
	@Test
	void vanillaDimensionsSayTheOnce() {
		assertEquals("in the nether", CompanionMenu.in("the_nether"));
		assertEquals("in the end", CompanionMenu.in("the_end"));
	}

	@Test
	void otherDimensionsGainThe() {
		assertEquals("in the overworld", CompanionMenu.in("overworld"));
		assertEquals("in the classroom", CompanionMenu.in("classroom"));
	}
}
