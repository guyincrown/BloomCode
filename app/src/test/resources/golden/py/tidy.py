import bf_runtime as rt

fmt = rt.fmt
fmt_deep = rt.fmt_deep

NAME = "tidy"
OPTIONS = []


async def run(ctx):
    if ctx.kind == "message":
        await ctx.raw.add_reaction(fmt(ctx, "👍"))
    if ctx.kind == "message":
        await ctx.raw.delete()
