# Just enough of discord.py to load a generated bot and fire events at it. Every outgoing call lands in SENT.
from . import app_commands, ui, http

SENT = []
CLIENTS = []


class Intents:
    @classmethod
    def none(cls):
        return cls()

    default = none


class InteractionType:
    application_command = 2
    component = 3


class ButtonStyle:
    primary = 1


class Object:
    def __init__(self, id):
        self.id = id


class Embed:
    def __init__(self, **kw):
        self.kw = kw


class Channel:
    def __init__(self, id):
        self.id = id

    async def send(self, content=None, **kw):
        SENT.append(("send", self.id, content if content is not None else kw))


class Client:
    def __init__(self, intents=None):
        self.intents = intents
        self.user = "Bot#1"
        self.handlers = {}
        self.http = http.HTTP(SENT)
        CLIENTS.append(self)

    def event(self, fn):
        self.handlers[fn.__name__] = fn
        return fn

    async def fetch_channel(self, id):
        return Channel(id)

    def run(self, token):
        pass


class Interaction:
    pass
