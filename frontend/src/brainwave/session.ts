/**
 * Two tokens, kept apart on purpose. The laptop's lasts a year and can only list the children and
 * check their pictures, so it stays in local storage. A child's can play, so it goes when the
 * window closes and the next child chooses who they are.
 */
const DEVICE = 'brainwave.laptop'
const CHILD = 'brainwave.child'

function store(storage: Storage, key: string, token: string | null) {
  if (token) storage.setItem(key, token)
  else storage.removeItem(key)
}

export const laptopToken = () => localStorage.getItem(DEVICE)
export const setLaptopToken = (token: string | null) => store(localStorage, DEVICE, token)
export const childToken = () => sessionStorage.getItem(CHILD)
export const setChildToken = (token: string | null) => store(sessionStorage, CHILD, token)
