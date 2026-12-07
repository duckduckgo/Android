// Model provider row label prefix -> text the Duck.ai chat shows for that provider's model.
const MATCHERS = {
    ChatGPT: 'GPT-',
    Claude: 'Claude',
    Gemma: 'Gemma',
};
const provider = Object.keys(MATCHERS).find(k => maestro.copiedText.startsWith(k));
output.modelMatcher = provider ? MATCHERS[provider] : null;
