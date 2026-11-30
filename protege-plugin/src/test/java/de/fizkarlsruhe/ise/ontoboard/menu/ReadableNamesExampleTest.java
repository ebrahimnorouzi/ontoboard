package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * D12 (1.156.0): the menus that explain readable names - ID ranges..., Rename IRIs... - gave the
 * egg's "'boiled egg' a class BoiledEgg" in every project, as the board's New subclass... did.
 * They give the project's own example, which TermMinter.classExample finds.
 */
class ReadableNamesExampleTest {

    @Test
    void theMenusExplainReadableNamesWithTheProjectsOwnExample() {
        String[] example = {"pizza base", "PizzaBase"};
        String ranges = IdRangesAction.doWhatHelp("pizza-idranges.owl", example);
        String rename = RenameAction.readableHelp(example);

        for (String text : new String[] {ranges, rename}) {
            assertTrue(text.contains("'pizza base' a class PizzaBase"), text);
            assertFalse(text.contains("boiled egg"), text);
        }
        assertTrue(ranges.contains("pizza-idranges.owl"), ranges);
    }
}
