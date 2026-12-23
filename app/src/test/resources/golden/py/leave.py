import bf_runtime as rt

fmt = rt.fmt
fmt_deep = rt.fmt_deep

EVENT = "memberLeave"
CUSTOM_ID = ""


async def run(ctx):
    await ctx.send({"content": fmt(ctx, "{username} left {server}")}, "123456789012345678")
