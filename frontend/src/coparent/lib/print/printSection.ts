/**
 * Prints one element of the page and nothing else, so the browser's Print dialog can save it as
 * a PDF. The element is marked for the print stylesheet (`.cp-print-target` under
 * `body.cp-printing`), every `<details>` inside it is opened so nothing folded is left out, and
 * all of that is put back once the dialog closes.
 */
export function printSection(element: HTMLElement | null) {
  if (!element) return;
  const closed = Array.from(element.querySelectorAll('details')).filter((details) => !details.open);
  closed.forEach((details) => {
    details.open = true;
  });
  element.classList.add('cp-print-target');
  document.body.classList.add('cp-printing');
  const restore = () => {
    element.classList.remove('cp-print-target');
    document.body.classList.remove('cp-printing');
    closed.forEach((details) => {
      details.open = false;
    });
    window.removeEventListener('afterprint', restore);
  };
  window.addEventListener('afterprint', restore);
  try {
    window.print();
  } finally {
    // Browsers that block in print() have already fired afterprint; this makes the rest match.
    if (document.body.classList.contains('cp-printing')) restore();
  }
}
