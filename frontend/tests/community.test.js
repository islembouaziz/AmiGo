import test from "node:test";
import assert from "node:assert/strict";
import { belongsToConversation, mergeMessages, readAuth } from "../src/useCommunity.js";

test("messages and typing cannot leak between friends or stranger sessions", () => {
  const friend = { kind: "friend", friend: { userId: "alice" } };
  assert.equal(belongsToConversation({ scope: "friend", friendId: "alice" }, friend), true);
  assert.equal(belongsToConversation({ scope: "friend", friendId: "bob" }, friend), false);
  assert.equal(belongsToConversation({ scope: "stranger", sessionId: "old" }, friend), false);
  const stranger = { kind: "stranger", sessionId: "new" };
  assert.equal(belongsToConversation({ scope: "stranger", sessionId: "old" }, stranger), false);
  assert.equal(belongsToConversation({ scope: "stranger", sessionId: "new" }, stranger), true);
  assert.equal(belongsToConversation({ scope: "friend", friendId: "new" }, stranger), false);
  assert.equal(belongsToConversation({}, null), false);
});
test("history loading preserves concurrent live messages and maps sent messages correctly", () => {
  const live = [{ id: "two", text: "live", side: "me", t: 20 }];
  const history = [{ id: "one", text: "old", senderUserId: "bob", createdAtEpochMillis: 10 }, { id: "two", text: "live", senderUserId: "alice", createdAtEpochMillis: 20 }];
  const result = mergeMessages(live, history, "alice");
  assert.equal(result.length, 2);
  assert.equal(result[0].side, "them");
  assert.equal(result[1].side, "me");
  assert.deepEqual(result.map(item => item.id), ["one", "two"]);
});
test("unavailable browser storage does not crash initial rendering", () => {
  assert.equal(readAuth(), null);
});
