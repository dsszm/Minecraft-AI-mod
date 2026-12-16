package dev.synapseplayer.brain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DirectiveParserTest {

    @Test
    void parsesOpenAiToolCallsResponse() {
        String response = """
                {
                  "choices": [
                    {
                      "message": {
                        "role": "assistant",
                        "content": null,
                        "tool_calls": [
                          {
                            "id": "call_1",
                            "type": "function",
                            "function": {
                              "name": "execute_action",
                              "arguments": "{\\"thought\\":\\"Player asked for oak logs\\",\\"say\\":\\"好的，我马上去砍点橡木！\\",\\"action\\":\\"gather\\",\\"args\\":{\\"block\\":\\"oak_log\\",\\"count\\":6}}"
                            }
                          }
                        ]
                      }
                    }
                  ]
                }
                """;

        ActionDirective d = DirectiveParser.parseCompletionResponse(response);
        assertEquals("gather", d.action());
        assertEquals("oak_log", d.getStringArg("block", ""));
        assertEquals(6, d.getIntArg("count", 0));
        assertEquals("好的，我马上去砍点橡木！", d.say());
        assertEquals("Player asked for oak logs", d.thought());
    }

    @Test
    void parsesMarkdownFencedJsonContent() {
        String raw = """
                Here is my plan:
                ```json
                {
                  "thought": "Getting dark, build shelter",
                  "say": "天快黑了，我搭个庇护所！",
                  "action": "build_shelter",
                  "args": {}
                }
                ```
                """;

        ActionDirective d = DirectiveParser.parseContentText(raw);
        assertEquals("build_shelter", d.action());
        assertEquals("天快黑了，我搭个庇护所！", d.say());
        assertEquals("Getting dark, build shelter", d.thought());
    }

    @Test
    void stripsDeepSeekReasonerThinkBlockBeforeJson() {
        String raw = """
                <think>
                The player wants a crafting table. I have oak logs, so I should craft planks first.
                </think>
                {"thought":"Craft planks from logs","say":"好嘞，我先把木头合成木板！","action":"craft","args":{"item":"oak_planks","count":4}}
                """;
        ActionDirective d = DirectiveParser.parseContentText(raw);
        assertEquals("craft", d.action());
        assertEquals("oak_planks", d.getStringArg("item", ""));
        assertEquals(4, d.getIntArg("count", 0));
        assertEquals("好嘞，我先把木头合成木板！", d.say());
    }

    @Test
    void fallsBackSafelyOnPlainText() {
        ActionDirective d = DirectiveParser.parseContentText("你好呀，我在旁边看着呢！");
        assertEquals("idle", d.action());
        assertEquals("你好呀，我在旁边看着呢！", d.say());
    }
}
