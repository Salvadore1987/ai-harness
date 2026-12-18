// Injected into the desktop app before the manual screenshots: replaces the fixture folders and
// the home folder in every text, title, placeholder and input value the page shows.
window.maskPaths = (replacements) => {
  const fix = (text) => replacements.reduce((result, [from, to]) => result.split(from).join(to), text);
  const walk = (root) => {
    const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    for (let node = walker.nextNode(); node !== null; node = walker.nextNode()) {
      const fixed = fix(node.nodeValue ?? '');
      if (fixed !== node.nodeValue) node.nodeValue = fixed;
    }
    if (root instanceof Element) {
      for (const element of [root, ...root.querySelectorAll('[title],[placeholder]')]) {
        for (const attribute of ['title', 'placeholder']) {
          const value = element.getAttribute(attribute);
          if (value !== null && fix(value) !== value) element.setAttribute(attribute, fix(value));
        }
      }
    }
    for (const input of document.querySelectorAll('input')) {
      if (fix(input.value) !== input.value) input.value = fix(input.value);
    }
  };
  walk(document.body);
  new MutationObserver((records) => {
    for (const record of records) {
      walk(record.type === 'characterData' ? (record.target.parentNode ?? record.target) : record.target);
      record.addedNodes.forEach((node) => walk(node));
    }
  }).observe(document.body, { subtree: true, childList: true, characterData: true, attributes: true });
};
