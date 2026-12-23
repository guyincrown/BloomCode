import bf_runtime as rt

fmt = rt.fmt
fmt_deep = rt.fmt_deep

EVENT = "message"
CUSTOM_ID = ""


async def run(ctx):
    rt.vars.set("user", "xp", ctx.user.id if ctx.user else None, rt.num(rt.vars.get("user", "xp", ctx.user.id if ctx.user else None)) + rt.num(fmt(ctx, "5")))
