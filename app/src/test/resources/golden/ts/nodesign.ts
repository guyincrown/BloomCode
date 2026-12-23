import * as rt from "../lib/runtime";
const { fmt, fmtDeep } = rt;

export default {
  prefix: "nodesign",
  options: [],
  async run(ctx: any) {
    // (design not found — pick one in BotForge)
    if (rt.cmp(fmt(ctx, "1"), "==", fmt(ctx, "2"))) {
      // (design not found — pick one in BotForge)
    } else {
      // (design not found — pick one in BotForge)
    }
  },
};
