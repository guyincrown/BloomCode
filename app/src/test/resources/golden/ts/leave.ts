import * as rt from "../lib/runtime";
const { fmt, fmtDeep } = rt;

export default {
  event: "memberLeave",
  customId: "",
  async run(ctx: any) {
    await ctx.send({ content: fmt(ctx, "{username} left {server}") }, "123456789012345678");
  },
};
