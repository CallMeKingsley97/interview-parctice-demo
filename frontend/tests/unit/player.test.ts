import { describe, expect, it } from "vitest";
import { PlayerQueue } from "../../src/audio/player";

describe("PlayerQueue playback", () => {
  it("reports playback only after the server end and every chunk", () => {
    const done: string[] = [];
    const player = new PlayerQueue();
    player.onPlaybackDone = (turnId) => done.push(turnId);
    player.beginTurn("turn-1");
    player.endTurn(false, 0);
    expect(done).toEqual([]);

    player.pushChunk({ turnId: "turn-1", seq: 0, dataBase64: "AAA=" });
    expect(done).toEqual(["turn-1"]);

    player.endTurn(false, 0);
    expect(done).toEqual(["turn-1"]);
  });

  it("does not report a cancelled turn", () => {
    const done: string[] = [];
    const player = new PlayerQueue();
    player.onPlaybackDone = (turnId) => done.push(turnId);
    player.beginTurn("turn-2");
    player.endTurn(true, 0);
    player.pushChunk({ turnId: "turn-2", seq: 0, dataBase64: "AAA=" });
    expect(done).toEqual([]);
  });
});
