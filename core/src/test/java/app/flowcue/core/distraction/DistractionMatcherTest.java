package app.flowcue.core.distraction;

import app.flowcue.core.distraction.DistractionMatcher.Foreground;
import app.flowcue.core.model.DistractionRule;
import app.flowcue.core.model.RuleKind;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DistractionMatcherTest {
    final DistractionRule discord = new DistractionRule(1, RuleKind.APP, "Discord.exe", "Discord", false, true, null);
    final DistractionRule shorts = new DistractionRule(2, RuleKind.WEBSITE, "YouTube Shorts", null, false, true, null);
    final DistractionRule youtube = new DistractionRule(3, RuleKind.WEBSITE, "- youtube", null, false, true, null);
    final DistractionRule lectures = new DistractionRule(4, RuleKind.WEBSITE, "lecture", null, true, true, null);

    @Test
    void matchesAppCaseInsensitiveWithOrWithoutExe() {
        assertTrue(DistractionMatcher.match(new Foreground("discord.exe", "x"), List.of(discord), null, false).isPresent());
        DistractionRule bare = new DistractionRule(5, RuleKind.APP, "steam", null, false, true, null);
        assertTrue(DistractionMatcher.match(new Foreground("Steam.exe", ""), List.of(bare), null, false).isPresent());
        assertTrue(DistractionMatcher.match(new Foreground("code.exe", ""), List.of(discord), null, false).isEmpty());
    }

    @Test
    void websiteRulesNeedOptInAndBrowser() {
        Foreground fg = new Foreground("chrome.exe", "Funny cat - YouTube Shorts");
        assertTrue(DistractionMatcher.match(fg, List.of(shorts), null, false).isEmpty());
        assertTrue(DistractionMatcher.match(fg, List.of(shorts), null, true).isPresent());
        Foreground notBrowser = new Foreground("notepad.exe", "YouTube Shorts ideas.txt");
        assertTrue(DistractionMatcher.match(notBrowser, List.of(shorts), null, true).isEmpty());
    }

    @Test
    void allowRuleWins() {
        Foreground fg = new Foreground("msedge.exe", "Linear algebra lecture 4 - YouTube");
        assertTrue(DistractionMatcher.match(fg, List.of(youtube, lectures), null, true).isEmpty());
        Foreground fun = new Foreground("msedge.exe", "Prank compilation - YouTube");
        assertTrue(DistractionMatcher.match(fun, List.of(youtube, lectures), null, true).isPresent());
    }

    @Test
    void disabledAndOtherProfileRulesIgnored() {
        DistractionRule off = new DistractionRule(6, RuleKind.APP, "discord.exe", null, false, false, null);
        DistractionRule other = new DistractionRule(7, RuleKind.APP, "discord.exe", null, false, true, 99L);
        Foreground fg = new Foreground("discord.exe", "");
        assertTrue(DistractionMatcher.match(fg, List.of(off, other), 1L, false).isEmpty());
        assertTrue(DistractionMatcher.match(fg, List.of(other), 99L, false).isPresent());
    }

    @Test
    void protectedProcesses() {
        assertTrue(DistractionMatcher.isProtected("Explorer.EXE"));
        assertTrue(DistractionMatcher.isProtected("taskmgr.exe"));
        assertFalse(DistractionMatcher.isProtected("discord.exe"));
    }
}
