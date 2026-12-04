import { LOCALE, cfg, t } from '../main.js';
export const tr = (...args) => t(...args); // some widgets below name a local `t` (a timer element), which hides the translator

// The locale API uses 1–7, the Date API uses 0–6.
export function weekStartDay() {
  const setting = cfg.display?.weekStart;
  if (setting === 'sunday') return 0;
  if (setting === 'auto') {
    try {
      const locale = new Intl.Locale(LOCALE);
      const info = locale.getWeekInfo?.() ?? locale.weekInfo;
      if (info) return info.firstDay % 7;
    } catch (_) {}
  }
  return 1;
}

export const QUOTES = [
  ['The best way out is always through.', 'Robert Frost'],
  ['Simplicity is the ultimate sophistication.', 'Leonardo da Vinci'],
  ['Well begun is half done.', 'Aristotle'],
  ['Premature optimization is the root of all evil.', 'Donald Knuth'],
  ['Talk is cheap. Show me the code.', 'Linus Torvalds'],
  ['First, solve the problem. Then, write the code.', 'John Johnson'],
  ['Programs must be written for people to read.', 'Harold Abelson'],
  ['Make it work, make it right, make it fast.', 'Kent Beck'],
  ['Deleted code is debugged code.', 'Jeff Sickel'],
  ['Waste no more time arguing what a good man should be. Be one.', 'Marcus Aurelius'],
  ['What stands in the way becomes the way.', 'Marcus Aurelius'],
  ['We suffer more often in imagination than in reality.', 'Seneca'],
  ['Luck is what happens when preparation meets opportunity.', 'Seneca'],
  ['Do what you can, with what you have, where you are.', 'Theodore Roosevelt'],
  ['Nothing in life is to be feared, it is only to be understood.', 'Marie Curie'],
  ['Imagination is more important than knowledge.', 'Albert Einstein'],
  ['Knowledge is power.', 'Francis Bacon'],
  ['Measure twice, cut once.', 'Proverb'],
  ['Rome wasn’t built in a day.', 'Proverb'],
  ['Drop by drop, a lake is formed.', 'Turkish proverb'],
  ['Patience is bitter, but its fruit is sweet.', 'Proverb'],
  ['A journey of a thousand miles begins with a single step.', 'Laozi'],
];

// The time in words, to the nearest five minutes ("quarter past ten").
const NUM_WORDS = ['twelve', 'one', 'two', 'three', 'four', 'five', 'six', 'seven', 'eight', 'nine', 'ten', 'eleven'];
export function timeInWords(d) {
  const total = d.getHours() * 60 + d.getMinutes();
  const r = Math.round(total / 5) * 5;
  const exact = r === total, over = total > r;
  const m = r % 60, hr = Math.floor(r / 60) % 24;
  const hourName = (x) => NUM_WORDS[x % 12];
  const minutes = { 5: 'five', 10: 'ten', 15: 'quarter', 20: 'twenty', 25: 'twenty-five', 30: 'half' };
  let main;
  if (m === 0) main = hr === 0 ? ['midnight'] : hr === 12 ? ['noon'] : [hourName(hr), "o'clock"];
  else if (m <= 30) main = [minutes[m], 'past', hourName(hr)];
  else main = [minutes[60 - m], 'to', hourName(hr + 1)];
  return { lead: exact ? "it's" : over ? "it's just after" : "it's almost", main };
}

